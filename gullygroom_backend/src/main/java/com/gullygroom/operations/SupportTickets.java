package com.gullygroom.operations;

import com.gullygroom.common.exception.BusinessRuleException;
import com.gullygroom.common.exception.ConflictException;
import com.gullygroom.common.exception.RateLimitExceededException;
import com.gullygroom.common.exception.ResourceNotFoundException;
import com.gullygroom.common.exception.ServiceUnavailableException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/support")
@Transactional
class SupportTickets {

    enum Category { ACCOUNT, BOOKING, PAYMENT, SHOP, SAFETY, OTHER }
    enum Status {
        OPEN, IN_PROGRESS, WAITING_CUSTOMER, RESOLVED, CLOSED;
        boolean canTransitionTo(Status next) {
            return switch (this) {
                case OPEN -> next == IN_PROGRESS || next == WAITING_CUSTOMER || next == RESOLVED;
                case IN_PROGRESS -> next == WAITING_CUSTOMER || next == RESOLVED;
                case WAITING_CUSTOMER -> next == IN_PROGRESS || next == RESOLVED;
                case RESOLVED -> next == IN_PROGRESS || next == CLOSED;
                case CLOSED -> false;
            };
        }
    }

    record CreateRequest(
            @NotNull UUID clientRequestId,
            @NotNull Category category,
            @NotBlank @Size(max = 120) String subject,
            @NotBlank @Size(min = 4, max = 5000) String message,
            Long shopId,
            UUID visitId
    ) {}

    record AdminUpdateRequest(
            @NotNull Status status,
            @NotNull Long version,
            @Size(max = 4000) String message
    ) {}
    record MessageRequest(@NotBlank @Size(min=1,max=5000) String message) {}

    private record Actor(long id, String role) {}

    private static final long MAX_ATTACHMENT = 5_000_000L;
    private final SalonAccess a;
    private final DocumentVault vault;
    private final PhotoIngestion photos;
    private final DocumentPdfValidator pdfValidator;
    private final Optional<DocumentScanner> scanner;
    private final Clock clock;
    private final Semaphore attachmentWork = new Semaphore(1);
    @Value("${SUPPORT_ATTACHMENT_STORAGE_ENABLED:false}") boolean attachmentStorageEnabled;

    SupportTickets(SalonAccess a, DocumentVault vault, PhotoIngestion photos,
            DocumentPdfValidator pdfValidator, Optional<DocumentScanner> scanner, Clock clock) {
        this.a = a;
        this.vault = vault;
        this.photos = photos;
        this.pdfValidator = pdfValidator;
        this.scanner = scanner;
        this.clock = clock;
    }

    @PostMapping("/tickets")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> create(@Valid @RequestBody CreateRequest input) {
        Actor actor = actor();
        if ("ADMIN".equals(actor.role())) throw new AccessDeniedException("Support requester role required.");
        if (a.exists("select 1 from support_tickets where requester=? and created_at>clock_timestamp()-interval '1 hour' offset 5 limit 1", actor.id()))
            throw new RateLimitExceededException(3600, "Support request limit reached.");
        Long shopId = validateReferences(actor, input.shopId(), input.visitId());
        UUID ticketId = UUID.randomUUID();
        int inserted = a.db.update("""
            insert into support_tickets(id,requester,requester_role,shop_id,visit_id,client_request_id,category,subject,status)
            values(?,?,?,?,?,?,?,?, 'OPEN') on conflict(requester,client_request_id) do nothing
            """, ticketId, actor.id(), actor.role(), shopId, input.visitId(), input.clientRequestId(),
            input.category().name(), input.subject().strip());
        if (inserted == 0) {
            UUID existing = a.db.queryForObject("select id from support_tickets where requester=? and client_request_id=?",
                    UUID.class, actor.id(), input.clientRequestId());
            return detail(existing, actor, false);
        }
        a.db.update("insert into support_ticket_messages(ticket,actor,actor_role,body) values(?,?,?,?)",
                ticketId, actor.id(), actor.role(), input.message().strip());
        a.db.update("insert into support_ticket_events(ticket,actor,action,status) values(?,?,'CREATED','OPEN')",
                ticketId, actor.id());
        return detail(ticketId, actor, false);
    }

    @GetMapping("/tickets")
    Map<String, Object> list(@RequestParam(defaultValue = "0") int page) {
        Actor actor = actor();
        if (page < 0 || page > 10000) throw new BusinessRuleException("Invalid support ticket page.");
        List<Map<String, Object>> rows = a.db.queryForList("""
            select t.id,t.category,t.subject,t.status,t.shop_id,t.visit_id,t.created_at,t.updated_at,t.version,
              (select count(*) from support_ticket_attachments f where f.ticket=t.id) attachments
            from support_tickets t where t.requester=? order by t.created_at desc,t.id desc limit 21 offset ?
            """, actor.id(), page * 20L);
        return Map.of("rows", rows.subList(0, Math.min(20, rows.size())), "more", rows.size() > 20, "page", page);
    }

    @GetMapping("/tickets/{id}")
    Map<String, Object> detail(@PathVariable UUID id) {
        return detail(id, actor(), false);
    }

    @PostMapping("/tickets/{id}/messages")
    Map<String,Object> reply(@PathVariable UUID id,@Valid @RequestBody MessageRequest input) {
        Actor actor=actor();
        if("ADMIN".equals(actor.role())) throw new AccessDeniedException("Use the support administrator route.");
        Map<String,Object> row=ownedTicket(id,actor);
        String status=(String)row.get("status");
        if("CLOSED".equals(status)) throw new ConflictException("Closed tickets cannot receive replies.");
        if(a.exists("select 1 from support_ticket_messages m join support_tickets t on t.id=m.ticket where t.requester=? and m.created_at>clock_timestamp()-interval '1 hour' offset 19 limit 1",actor.id())) throw new RateLimitExceededException(3600,"Support reply limit reached.");
        String next="WAITING_CUSTOMER".equals(status)?"IN_PROGRESS":status;
        a.db.update("insert into support_ticket_messages(ticket,actor,actor_role,body) values(?,?,?,?)",id,actor.id(),actor.role(),input.message().strip());
        a.db.update("update support_tickets set status=?,updated_at=clock_timestamp(),version=version+1 where id=?",next,id);
        a.db.update("insert into support_ticket_events(ticket,actor,action,status) values(?,?,'MESSAGE_ADDED',?)",id,actor.id(),next);
        return detail(id,actor,false);
    }

    @GetMapping("/admin/tickets")
    @PreAuthorize("hasRole('ADMIN')")
    Map<String, Object> adminList(@RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) Status status) {
        if (page < 0 || page > 10000) throw new BusinessRuleException("Invalid support ticket page.");
        long admin = actor().id();
        List<Map<String, Object>> rows = a.db.queryForList("""
            select t.id,t.requester,t.requester_role,t.category,t.subject,t.status,t.shop_id,t.visit_id,
              t.created_at,t.updated_at,t.version,(select count(*) from support_ticket_attachments f where f.ticket=t.id) attachments
            from support_tickets t where (?::text is null or t.status=?)
            order by t.updated_at desc,t.id desc limit 21 offset ?
            """, status == null ? null : status.name(), status == null ? null : status.name(), page * 20L);
        return Map.of("rows", rows.subList(0, Math.min(20, rows.size())), "more", rows.size() > 20, "page", page, "reviewer", admin);
    }

    @PatchMapping("/admin/tickets/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    Map<String, Object> adminUpdate(@PathVariable UUID id, @Valid @RequestBody AdminUpdateRequest input) {
        long admin = actor().id();
        Map<String, Object> ticket = ticket(id);
        Status previous = Status.valueOf((String) ticket.get("status"));
        if (!previous.canTransitionTo(input.status())) throw new BusinessRuleException("That support ticket status transition is not allowed.");
        int changed = a.db.update("update support_tickets set status=?,updated_at=clock_timestamp(),version=version+1 where id=? and version=?",
                input.status().name(), id, input.version());
        SalonAccess.changed(changed);
        a.db.update("insert into support_ticket_events(ticket,actor,action,status) values(?,?,'STATUS_CHANGED',?)",
                id, admin, input.status().name());
        if (input.message() != null && !input.message().isBlank()) {
            a.db.update("insert into support_ticket_messages(ticket,actor,actor_role,body) values(?,?,'ADMIN',?)",
                    id, admin, input.message().strip());
        }
        return detail(id, actor(), true);
    }

    @PostMapping(value = "/tickets/{id}/attachments", consumes = {"application/pdf", "image/jpeg", "image/png"})
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> attach(@PathVariable UUID id, HttpServletRequest request) throws IOException {
        Actor actor = actor();
        ownedTicket(id, actor);
        if (!attachmentStorageEnabled) throw new ServiceUnavailableException("Support attachments are not configured.");
        long length = request.getContentLengthLong();
        if (length <= 0 || length > MAX_ATTACHMENT || request.getHeader("Content-Encoding") != null)
            throw new BusinessRuleException("Attachment must be non-empty and up to 5 MB.");
        if (!attachmentWork.tryAcquire()) throw new ServiceUnavailableException("Attachment processing is busy.");
        String mime = request.getContentType();
        UUID attachmentId = UUID.randomUUID();
        String key = "gg_support_" + attachmentId + ".bin";
        String provider = vault.provider();
        long storageVersion = 0;
        try {
            byte[] raw = MediaController.bounded(request.getInputStream(), length, System.nanoTime() + 10_000_000_000L).readNBytes((int) MAX_ATTACHMENT + 1);
            if (raw.length == 0 || raw.length > MAX_ATTACHMENT) throw new BusinessRuleException("Attachment must be non-empty and up to 5 MB.");
            byte[] clean;
            String cleanMime;
            if ("application/pdf".equalsIgnoreCase(mime)) {
                pdfValidator.validate(raw);
                clean = raw;
                cleanMime = "application/pdf";
            } else if ("image/jpeg".equalsIgnoreCase(mime) || "image/png".equalsIgnoreCase(mime)) {
                clean = photos.sanitize(new java.io.ByteArrayInputStream(raw), 5_000_000, 6000, 20_000_000);
                cleanMime = "image/jpeg";
            } else {
                throw new BusinessRuleException("Choose a JPEG, PNG, or PDF attachment.");
            }
            if (!scan(clean))
                throw new ServiceUnavailableException("Attachment did not pass the required security scan.");
            ownedTicket(id, actor);
            if (a.exists("select 1 from support_ticket_attachments where ticket=? offset 5 limit 1", id))
                throw new BusinessRuleException("A ticket can have at most five attachments.");
            storageVersion = vault.put(key, clean);
            a.db.update("insert into support_ticket_attachments(id,ticket,uploader,storage_provider,storage_key,storage_version,mime_type,byte_count,scan_state) values(?,?,?,?,?,?,?,?, 'CLEAN')",
                    attachmentId, id, actor.id(), provider, key, storageVersion, cleanMime, clean.length);
            a.db.update("insert into support_ticket_events(ticket,actor,action,status) values(?,?,'ATTACHMENT_ADDED',(select status from support_tickets where id=?))",
                    id, actor.id(), id);
            return Map.of("id", attachmentId, "mimeType", cleanMime, "bytes", clean.length, "scan", "CLEAN");
        } catch (RuntimeException | IOException ex) {
            if (storageVersion > 0) {
                try { vault.delete(provider, key); } catch (RuntimeException ignored) { /* orphan cleanup is reconciled separately */ }
            }
            throw ex;
        } finally {
            attachmentWork.release();
        }
    }

    @GetMapping("/tickets/{id}/attachments/{attachmentId}")
    ResponseEntity<byte[]> download(@PathVariable UUID id, @PathVariable UUID attachmentId) {
        Actor actor = actor();
        Map<String, Object> ticket = ownedTicket(id, actor);
        Map<String, Object> file = a.one("select storage_provider,storage_key,storage_version,mime_type from support_ticket_attachments where ticket=? and id=? and scan_state='CLEAN'",
                id, attachmentId);
        byte[] content = vault.read((String) file.get("storage_provider"), (String) file.get("storage_key"), ((Number) file.get("storage_version")).longValue());
        String mime = (String) file.get("mime_type");
        String ext = "application/pdf".equals(mime) ? "pdf" : "jpg";
        return ResponseEntity.ok().cacheControl(CacheControl.noStore().cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "sandbox")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("support-" + attachmentId + "." + ext).build().toString())
                .contentType(MediaType.parseMediaType(mime)).body(content);
    }

    private Actor actor() {
        long id = a.actor();
        Map<String, Object> row = a.one("select role,account_status from users where id=?", id);
        String role = (String) row.get("role");
        if (!"ACTIVE".equals(row.get("account_status")) || !("CUSTOMER".equals(role) || "OWNER".equals(role) || "STAFF".equals(role) || isAdmin()))
            throw new AccessDeniedException("Active account required.");
        return new Actor(id, role);
    }

    private boolean scan(byte[] bytes) {
        if (scanner.isEmpty()) return false;
        FutureTask<DocumentScanner.Result> task=new FutureTask<>(()->scanner.get().scan(bytes.clone()));
        Thread.startVirtualThread(task);
        try { return task.get(8,TimeUnit.SECONDS)==DocumentScanner.Result.CLEAN; }
        catch (InterruptedException ex) { Thread.currentThread().interrupt(); return false; }
        catch (Exception ex) { return false; }
        finally { task.cancel(true); }
    }

    private boolean isAdmin() {
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
    }

    private Long validateReferences(Actor actor, Long requestedShop, UUID visitId) {
        if (visitId != null) {
            var row = a.one("""
                select v.shop from gg_visits v where v.id=? and (
                  (v.customer=? and ?='CUSTOMER') or
                  (?='OWNER' and exists(select 1 from shops s where s.id=v.shop and s.owner_user_id=?)) or
                  (?='STAFF' and exists(select 1 from shop_staff t where t.shop_id=v.shop and t.user_id=? and t.status='ACTIVE')))
                """, visitId, actor.id(), actor.role(), actor.role(), actor.id(), actor.role(), actor.id());
            long visitShop = ((Number) row.get("shop")).longValue();
            if (requestedShop != null && requestedShop != visitShop) throw new ResourceNotFoundException("Support reference unavailable.");
            return visitShop;
        }
        if (requestedShop == null) return null;
        boolean allowed = switch (actor.role()) {
            case "OWNER" -> a.exists("select 1 from shops where id=? and owner_user_id=?", requestedShop, actor.id());
            case "STAFF" -> a.exists("select 1 from shop_staff where shop_id=? and user_id=? and status='ACTIVE'", requestedShop, actor.id());
            case "CUSTOMER" -> a.exists("select 1 from shops where id=? and status='ACTIVE'", requestedShop);
            default -> false;
        };
        if (!allowed) throw new ResourceNotFoundException("Support reference unavailable.");
        return requestedShop;
    }

    private Map<String, Object> ticket(UUID id) {
        return a.one("select id,requester,requester_role,category,subject,status,shop_id,visit_id,created_at,updated_at,version from support_tickets where id=?", id);
    }

    private Map<String, Object> ownedTicket(UUID id, Actor actor) {
        Map<String, Object> ticket = ticket(id);
        if (!isAdmin() && actor.id() != ((Number) ticket.get("requester")).longValue())
            throw new ResourceNotFoundException("Support ticket not found.");
        return ticket;
    }

    private Map<String, Object> detail(UUID id, Actor actor, boolean admin) {
        Map<String, Object> ticket = ticket(id);
        if (!admin && !isAdmin() && ((Number) ticket.get("requester")).longValue() != actor.id())
            throw new ResourceNotFoundException("Support ticket not found.");
        Map<String, Object> result = new java.util.LinkedHashMap<>(ticket);
        result.put("messages", a.db.queryForList("select id,actor_role,body,created_at from support_ticket_messages where ticket=? order by id", id));
        result.put("attachments", a.db.queryForList("select id,mime_type,byte_count,created_at from support_ticket_attachments where ticket=? and scan_state='CLEAN' order by created_at,id", id));
        return result;
    }
}
