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
            String key="gg_doc_"+id+".bin";
            tx.executeWithoutResult(status->{
                a.owner(shop);
                if(replace!=null) a.one("select id from shop_documents where "+CURRENT+" and id=? and category=?",
                    shop,replace,category.name());
                a.db.update("""
                    insert into shop_documents(id,shop_id,category,storage_key,document_type,storage_provider,
                       verification_status,replaces,expires_at)
                    values(?,?,?,?,?,?,'QUARANTINE',?,now()+cast(? as integer)*interval '1 day')
                    """,id,shop,category.name(),key,type,provider,replace,days);
                audit(id,actor,"SUBMITTED");
            });
            long version;
            try { version=vault.put(key,bytes); }
            catch(RuntimeException e) {
                audit(id,actor,"STORAGE_UNCONFIRMED");
                throw e;
            }
            Result result=scan(bytes);
            String next=result==Result.CLEAN ? "PENDING" : "QUARANTINE";
            tx.executeWithoutResult(status->{
                a.owner(shop);
                SalonAccess.changed(a.db.update("update shop_documents set storage_version=?,scan_state=?,verification_status=? where "+
                    CURRENT+" and id=? and scan_state='PENDING'",version,result.name(),next,shop,id));
                audit(id,actor,"SCAN_"+result);
                if(result==Result.CLEAN && replace!=null) {
                    SalonAccess.changed(a.db.update("update shop_documents set verification_status='REPLACED' where "+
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
        String filter=CURRENT+" and id=? and scan_state='CLEAN' and storage_provider=?";
        var row=a.one("select storage_key,storage_version,document_type from shop_documents where "+filter,shop,id,vault.provider());
        byte[] data=vault.read((String)row.get("storage_key"),(long)row.get("storage_version"));
        authorize(scope,shop);
        a.one("select id from shop_documents where "+filter,shop,id,vault.provider());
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
            SalonAccess.changed(a.db.update("update shop_documents set verification_status='REVOKED' where "+CURRENT+" and id=?",shop,id));
            audit(id,actor,"REVOKED");
        });
    }
}
