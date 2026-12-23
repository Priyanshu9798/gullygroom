package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import com.gullygroom.shop.DocumentCategory;
import com.gullygroom.operations.DocumentScanner.Result;
import jakarta.servlet.http.HttpServletRequest;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.scheduling.annotation.Scheduled;

@RestController
@RequestMapping("/api/v1")
class VerificationDocuments {
    private final SalonAccess a;
    private final TransactionTemplate tx;
    private final DocumentVault vault;
    private final PhotoIngestion images;
    private final Optional<DocumentScanner> scanner;
    private final Semaphore uploads=new Semaphore(1), scanning=new Semaphore(1);
    @Value("${DOCUMENT_RETENTION_DAYS:}") Integer days;

    VerificationDocuments(SalonAccess a,TransactionTemplate tx,DocumentVault vault,
                          PhotoIngestion images,Optional<DocumentScanner> scanner) {
        this.a=a; this.tx=tx; this.vault=vault; this.images=images; this.scanner=scanner;
    }
    private long authorize(String scope,long shop) {
        if("owner".equals(scope)) return a.owner(shop);
        long actor=a.actor();
        if(!"admin".equals(scope) || !a.exists("""
            select 1 from document_verification_reviewers r join users u on u.id=r.user_id
            where r.user_id=? and u.role='ADMIN' and u.account_status='ACTIVE'
            """,actor)) throw new AccessDeniedException("Document reviewer permission required.");
        return actor;
    }

    private void audit(UUID id,long actor,String action) {
        a.db.update("insert into document_verification_events(document_id,actor_id,action) values(?,?,?)",id,actor,action);
    }
    private void systemAudit(UUID id,String action) {
        a.db.update("insert into document_verification_events(document_id,actor_id,action,system_event) values(?,null,?,true) on conflict do nothing",id,action);
    }
    private static final String CURRENT="""
        shop_id=? and document_type is not null and verification_status not in ('REVOKED','REPLACED')
        and (expires_at is null or expires_at>now())
        """;
    @GetMapping("/{scope:owner|admin}/shops/{shop}/documents")
    ResponseEntity<List<Map<String,Object>>> list(@PathVariable String scope,@PathVariable long shop) {
        authorize(scope,shop);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore().cachePrivate()).body(a.db.queryForList(
            "select id,category,verification_status,scan_state,created_at,expires_at from shop_documents where "+CURRENT+
            ("admin".equals(scope) ? " and scan_state='CLEAN'" : "")+" order by created_at desc",shop));
    }

    private Result scan(byte[] bytes) {
        if(scanner.isEmpty()) return Result.UNAVAILABLE;
        if(!scanning.tryAcquire()) return Result.FAILED;
        var task=new FutureTask<>(()->scanner.get().scan(bytes.clone()));
        Thread.startVirtualThread(()->{try {task.run();} finally {scanning.release();}});
        try { return Objects.requireNonNull(task.get(8,TimeUnit.SECONDS)); }
        catch(InterruptedException ex) { Thread.currentThread().interrupt(); return Result.FAILED; }
        catch(Exception ex) { return Result.FAILED; }
        finally { task.cancel(true); }
    }

    private static void require(boolean ok) {
        if(!ok) throw new BusinessRuleException("Invalid document or document state.");
    }

    void validate(String type,byte[] bytes) {
        require(bytes.length>0 && bytes.length<=5000000 && type!=null);
        if("application/pdf".equals(type)) {
            // Structural screening only. Never render a PDF inside the application.
            String s=new String(bytes,StandardCharsets.ISO_8859_1);
            int marker=s.lastIndexOf("startxref");
            require(marker>0 && s.stripTrailing().endsWith("%%EOF"));
            String pointer=s.substring(marker+9,s.lastIndexOf("%%EOF")).trim();
            require(pointer.matches("[0-9]{1,7}"));
            int offset=Integer.parseInt(pointer);
            require(offset>0 && offset<marker && (s.startsWith("xref",offset) ||
                s.substring(offset,marker).contains("/XRef")));
            require(s.startsWith("%PDF-") && s.contains("/Root") && s.contains("/Type")
                && s.contains("/Catalog") && s.contains("endobj") && s.contains("startxref")
                && s.stripTrailing().endsWith("%%EOF") && !s.contains("/Encrypt"));
        } else {
            require(bytes.length>=8 && (("image/jpeg".equals(type) && bytes[0]==-1 && bytes[1]==-40)
                || ("image/png".equals(type) && bytes[0]==(byte)137 && bytes[1]==80)));
            images.sanitize(new ByteArrayInputStream(bytes),5000000,6000,20000000);
        }
    }

    record Receipt(UUID id,Result scan,String status) {}
    @PostMapping(value="/owner/shops/{shop}/documents",consumes={"image/jpeg","image/png","application/pdf"})
    Receipt upload(@PathVariable long shop,@RequestParam DocumentCategory category,
                   @RequestParam(required=false) UUID replace,HttpServletRequest req) throws IOException {
        long actor=a.owner(shop);
        long length=req.getContentLengthLong();
        require(length<=5000000 && req.getHeader("Content-Encoding")==null && (days==null || days>0));
        String provider=vault.provider();
        if(!uploads.tryAcquire()) throw new ServiceUnavailableException("Document processor busy.");
        try {
            var bytes=MediaController.bounded(req.getInputStream(),length,System.nanoTime()+10000000000L).readNBytes(5000001);
            String type=req.getContentType();
            validate(type,bytes);
            UUID id=UUID.randomUUID();
            UUID uploadClaim=UUID.randomUUID();
            String key="gg_doc_"+id+".bin";
            tx.executeWithoutResult(status->{
                a.owner(shop);
                if(replace!=null) a.one("select id from shop_documents where "+CURRENT+" and id=? and category=?",
                    shop,replace,category.name());
                a.db.update("""
                    insert into shop_documents(id,shop_id,category,storage_key,document_type,storage_provider,
                       verification_status,replaces,expires_at,upload_state,upload_claim,upload_deadline)
                    values(?,?,?,?,?,?,'QUARANTINE',?,now()+cast(? as integer)*interval '1 day','ACTIVE',?,now()+interval '120 seconds')
                    """,id,shop,category.name(),key,type,provider,replace,days,uploadClaim);
                audit(id,actor,"SUBMITTED");
            });
            long version;
            try { version=vault.put(key,bytes); }
            catch(RuntimeException e) {
                tx.executeWithoutResult(status->{
                    int changed=a.db.update("update shop_documents set upload_state='UNCERTAIN',upload_deadline=now()+interval '30 seconds',uncertain_since=coalesce(uncertain_since,now()),upload_attempts=upload_attempts+1 where id=? and upload_state='ACTIVE' and upload_claim=?",id,uploadClaim);
                    if(changed==1) systemAudit(id,"UPLOAD_UNCERTAIN");
                });
                throw e;
            }
            try {
                tx.executeWithoutResult(status->{
                    int changed=a.db.update("update shop_documents set storage_version=?,upload_state='CONFIRMED',upload_claim=null,upload_deadline=now()+interval '120 seconds' where id=? and upload_state='ACTIVE' and upload_claim=? and verification_status='QUARANTINE'",version,id,uploadClaim);
                    if(changed!=1) throw new ConflictException("Document upload was revoked or superseded.");
                });
            } catch(RuntimeException ex) {
                try { tx.executeWithoutResult(status->{ a.db.update("update shop_documents set upload_state='UNCERTAIN',uncertain_since=coalesce(uncertain_since,now()),upload_deadline=now()+interval '30 seconds' where id=? and upload_claim=? and upload_state='ACTIVE'",id,uploadClaim); }); }
                catch(RuntimeException ignored) { }
                throw ex;
            }
            Result result=scan(bytes);
            String next=result==Result.CLEAN ? "PENDING" : "QUARANTINE";
            tx.executeWithoutResult(status->{
                a.owner(shop);
                SalonAccess.changed(a.db.update("update shop_documents set scan_state=?,verification_status=?,upload_deadline=null where "+
                    CURRENT+" and id=? and scan_state='PENDING' and upload_state='CONFIRMED'",result.name(),next,shop,id));
                audit(id,actor,"SCAN_"+result);
                if(result==Result.CLEAN && replace!=null) {
                    SalonAccess.changed(a.db.update("update shop_documents set verification_status='REPLACED',purge_state='PENDING',purge_after=now()+interval '5 seconds' where "+
                        CURRENT+" and id=? and category=?",shop,replace,category.name()));
                    audit(replace,actor,"REPLACED");
                }
            });
            return new Receipt(id,result,next);
        } finally { uploads.release(); }
    }

    @GetMapping("/{scope:owner|admin}/shops/{shop}/documents/{id}")
    ResponseEntity<byte[]> download(@PathVariable String scope,@PathVariable long shop,@PathVariable UUID id) {
        long actor=authorize(scope,shop);
        String filter=CURRENT+" and id=? and scan_state='CLEAN'";
        var row=a.one("select storage_key,storage_version,document_type,storage_provider from shop_documents where "+filter,shop,id);
        byte[] data=vault.read((String)row.get("storage_provider"),(String)row.get("storage_key"),(long)row.get("storage_version"));
        authorize(scope,shop);
        a.one("select id from shop_documents where "+filter,shop,id);
        audit(id,actor,"DOWNLOAD");
        String type=(String)row.get("document_type");
        String ext=switch(type){case "image/png" -> "png"; case "image/jpeg" -> "jpg"; default -> "pdf";};
        return ResponseEntity.ok().cacheControl(CacheControl.noStore().cachePrivate())
            .header("X-Content-Type-Options","nosniff").header("Content-Security-Policy","sandbox")
            .header("Content-Disposition","attachment; filename=verification."+ext)
            .contentType(MediaType.parseMediaType(type)).body(data);
    }

    enum Decision { APPROVED, REJECTED }
    @PostMapping("/admin/shops/{shop}/documents/{id}/decision")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void decide(@PathVariable long shop,@PathVariable UUID id,@RequestParam Decision decision) {
        tx.executeWithoutResult(status->{
            long actor=authorize("admin",shop);
            SalonAccess.changed(a.db.update("update shop_documents set verification_status=? where "+CURRENT+
                " and id=? and scan_state='CLEAN' and verification_status='PENDING'",decision.name(),shop,id));
            audit(id,actor,decision.name());
        });
    }

    @DeleteMapping("/owner/shops/{shop}/documents/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable long shop,@PathVariable UUID id) {
        tx.executeWithoutResult(status->{
            long actor=a.owner(shop);
            SalonAccess.changed(a.db.update("update shop_documents set verification_status='REVOKED',purge_state='PENDING',purge_after=now()+interval '5 seconds' where "+CURRENT+" and id=?",shop,id));
            audit(id,actor,"REVOKED");
        });
    }

    // Access is revoked in the transaction above. Provider deletion is asynchronous and
    // only marked complete after a later authenticated GET confirms 404.
    @Scheduled(initialDelayString="${DOCUMENT_PURGE_POLL_MS:10000}",fixedDelayString="${DOCUMENT_PURGE_POLL_MS:10000}")
    void purgeDocuments() {
        if (!vault.purgeEnabled()) return;
        // Expiry already blocks reads through CURRENT; persist that lifecycle as a
        // revocation and enqueue exactly once for provider-specific deletion.
        tx.executeWithoutResult(s->{
        var expired=a.db.queryForList("""
            update shop_documents set verification_status='REVOKED',purge_state='PENDING',purge_after=now(),purge_attempts=0
            where document_type is not null and expires_at<=now()
              and verification_status not in ('REVOKED','REPLACED') and purge_state='NONE'
            returning id
            """);
        for(var row:expired) systemAudit((UUID)row.get("id"),"DOCUMENT_EXPIRED");
        });
        // Atomically claim due rows by moving purge_after to a lease deadline.
        // SKIP LOCKED makes overlapping replicas take distinct jobs; the lease
        // expires after a process crash so another replica can recover the work.
        var jobs=a.db.queryForList("""
            update shop_documents d set purge_after=now()+interval '120 seconds',purge_claim=gen_random_uuid()
            where d.id in (select id from shop_documents where purge_state='PENDING'
              and purge_after<=now() and storage_version is not null
              order by purge_after for update skip locked limit 1)
            returning d.id,d.storage_key,d.storage_version,d.purge_attempts,d.storage_provider,d.purge_claim
            """);
        for(var job:jobs) {
            UUID id=(UUID)job.get("id"); String object=(String)job.get("storage_key");
            String provider=(String)job.get("storage_provider");
            UUID claim=(UUID)job.get("purge_claim");
            long version=((Number)job.get("storage_version")).longValue(); int attempts=((Number)job.get("purge_attempts")).intValue();
            try {
                if(vault.exists(provider,object,version)) vault.delete(provider,object);
                boolean absent=false;
                for(int i=0;i<4;i++) {
                    try { Thread.sleep(1000L*(i+1)); } catch(InterruptedException ex) { Thread.currentThread().interrupt(); break; }
                    if(!vault.exists(provider,object,version)) { absent=true; break; }
                }
                if(absent) tx.executeWithoutResult(s->{
                    var changed=a.db.queryForList("update shop_documents set purge_state='DELETED',purge_after=null,purge_claim=null,purge_attempts=purge_attempts+1 where id=? and purge_state='PENDING' and purge_claim=? returning id",id,claim);
                    if(!changed.isEmpty()) systemAudit(id,"PROVIDER_DELETION_CONFIRMED");
                });
                else retryPurge(id,attempts,claim);
            } catch(RuntimeException ex) { retryPurge(id,attempts,claim); }
        }
    }

    @Scheduled(initialDelayString="${DOCUMENT_UPLOAD_RECONCILE_MS:15000}",fixedDelayString="${DOCUMENT_UPLOAD_RECONCILE_MS:15000}")
    void reconcileUploads() {
        if(!vault.reconciliationEnabled()) return;
        String provider=vault.reconciliationProvider();
        var jobs=a.db.queryForList("""
            update shop_documents d set upload_state='UNCERTAIN',upload_claim=gen_random_uuid(),
              upload_deadline=now()+interval '120 seconds',uncertain_since=coalesce(uncertain_since,now())
            where d.id in (select id from shop_documents where storage_provider=?
              and ((upload_state in ('ACTIVE','UNCERTAIN') and coalesce(upload_deadline,uncertain_since,now()-interval '1 second')<=now())
                or (upload_state='CONFIRMED' and scan_state='PENDING' and coalesce(upload_deadline,uncertain_since,now()-interval '1 second')<=now()))
              and ( ? or verification_status in ('REVOKED','REPLACED') or (expires_at is not null and expires_at<=now()) or purge_state='PENDING')
              order by upload_deadline for update skip locked limit 1)
            returning d.id,d.shop_id,d.storage_key,d.storage_version,d.verification_status,d.expires_at,d.upload_claim,d.document_type,d.replaces,d.purge_state,d.upload_attempts
            """,provider,vault.enabled());
        for(var job:jobs) {
            UUID id=(UUID)job.get("id"), claim=(UUID)job.get("upload_claim");
            String object=(String)job.get("storage_key");
            try {
                // Version 1 is a Stratus-specific contract. Never infer it for Cloudinary.
                int uploadAttempts=((Number)job.get("upload_attempts")).intValue();
                if(!vault.exists(provider,object,1)) { retryUpload(id,claim,uploadAttempts); continue; }
                boolean dead=Set.of("REVOKED","REPLACED").contains(job.get("verification_status")) ||
                    job.get("expires_at")!=null && ((java.sql.Timestamp)job.get("expires_at")).toInstant().isBefore(java.time.Instant.now()) ||
                    "PENDING".equals(job.get("purge_state"));
                if(dead) {
                    tx.executeWithoutResult(s->{
                        int changed=a.db.update("update shop_documents set storage_version=1,purge_state='PENDING',purge_after=now(),upload_state='ABANDONED',upload_claim=null where id=? and upload_claim=? and upload_state='UNCERTAIN'",id,claim);
                        if(changed==1) systemAudit(id,"ABANDONED_UPLOAD_RECONCILED");
                    });
                    continue;
                }
                byte[] plain=vault.read(provider,object,1);
                Result result;
                try { validate((String)job.get("document_type"),plain); result=scan(plain); }
                catch(RuntimeException invalid) { result=Result.FAILED; }
                Result finalResult=result;
                tx.executeWithoutResult(s->{
                    int changed=a.db.update("update shop_documents set storage_version=1,upload_state='CONFIRMED',upload_claim=null,upload_deadline=null,scan_state=?,verification_status=? where id=? and upload_claim=? and upload_state='UNCERTAIN' and verification_status='QUARANTINE' and (expires_at is null or expires_at>now()) and purge_state='NONE'",finalResult.name(),finalResult==Result.CLEAN?"PENDING":"QUARANTINE",id,claim);
                    if(changed==1) {
                        if(finalResult==Result.CLEAN && job.get("replaces") instanceof UUID previous) {
                            int oldChanged=a.db.update("update shop_documents set verification_status='REPLACED',purge_state='PENDING',purge_after=now() where id=? and verification_status not in ('REVOKED','REPLACED') and purge_state='NONE'",previous);
                            if(oldChanged==1) systemAudit(previous,"REPLACED_BY_RECOVERY");
                        }
                        systemAudit(id,"UPLOAD_RECONCILED_"+finalResult);
                    }
                });
            } catch(RuntimeException ex) {
                retryUpload(id,claim,((Number)job.get("upload_attempts")).intValue());
            }
        }
    }

    private void retryPurge(UUID id,int attempts,UUID claim) {
        int seconds=Math.min(3600, 10 << Math.min(8,attempts));
        a.db.update("update shop_documents set purge_attempts=purge_attempts+1,purge_after=now()+(? * interval '1 second'),purge_claim=null where id=? and purge_state='PENDING' and purge_claim=?",seconds,id,claim);
    }
    private void retryUpload(UUID id,UUID claim,int attempts) {
        int seconds=Math.min(3600,10 << Math.min(8,attempts));
        a.db.update("update shop_documents set upload_attempts=upload_attempts+1,upload_deadline=now()+(? * interval '1 second') where id=? and upload_claim=? and upload_state='UNCERTAIN'",seconds,id,claim);
    }
}
