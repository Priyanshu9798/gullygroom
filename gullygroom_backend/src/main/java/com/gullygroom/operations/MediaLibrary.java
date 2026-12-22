package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class MediaLibrary {
    enum Kind { COVER, GALLERY, BARBER, PORTFOLIO, SERVICE, AVATAR, REVIEW }
    record Target(Kind kind, Long shop, long target) {
        boolean many() { return kind==Kind.GALLERY || kind==Kind.PORTFOLIO || kind==Kind.REVIEW; }
    }
    public record Delivery(long version,int width,int height,Map<Integer,String> webp,String jpeg) {
        public Map<Integer,String> sources() {
            var legacy=new TreeMap<>(webp);
            if(!legacy.isEmpty()) legacy.put(legacy.firstKey(),jpeg);
            return legacy;
        }
    }
    record Item(UUID id, Kind kind, long target, int width, int height, Map<Integer,String> sources,Delivery delivery) {}
    record Library(boolean enabled,boolean deliveryEnabled,long maxBytes,int maxEdge,long maxPixels,int capacity,List<Item> items) {}
    record Ticket(UUID id,Instant expires) {}
    private final SalonAccess a;
    private final MediaProvider provider;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final PhotoIngestion processor;
    private final AtomicBoolean cleaning = new AtomicBoolean();

    @Value("${MEDIA_MAX_BYTES:5000000}") long maxBytes;
    @Value("${MEDIA_MAX_EDGE:6000}") int maxEdge;
    @Value("${MEDIA_MAX_PIXELS:20000000}") long maxPixels;
    @Value("${MEDIA_GALLERY_LIMIT:12}") int galleryLimit;
    @Value("${MEDIA_SHOP_LIMIT:100}") int shopLimit;
    @Value("${MEDIA_REVIEW_SHOP_LIMIT:100}") int reviewShopLimit;
    @Value("${MEDIA_GRANTS_PER_HOUR:30}") int grants;
    private static final Set<String> FORMATS=Set.of("jpg","jpeg","png","webp");

    MediaLibrary(SalonAccess a,MediaProvider provider,TransactionTemplate tx,Clock clock,PhotoIngestion processor) {
        this.a=a;
        this.provider=provider;
        this.tx=tx;
        this.clock=clock;
        this.processor=processor;
    }

    @jakarta.annotation.PostConstruct
    void limits() {
        shopLimit=Math.clamp(shopLimit,1,10000);
        reviewShopLimit=Math.clamp(reviewShopLimit,1,10000);
        maxBytes=Math.min(5_000_000,Math.max(1,maxBytes));
        maxEdge=Math.min(6000,Math.max(1,maxEdge));
        maxPixels=Math.min(20_000_000,Math.max(1,maxPixels));
    }

    private static void require(boolean ok) {
        if(!ok) throw new ConflictException("Photo selection changed or expired. Refresh and try again.");
    }
    private void access(Target t,boolean lock) {
        long user=a.actor();
        if(lock) a.one("select id from users where id=? and account_status='ACTIVE' for update",user);
        if(t.kind==Kind.REVIEW) {
            reviewOwner(t,lock,true);
            return;
        }
        if(t.kind==Kind.AVATAR) {
            if(t.shop!=null || t.target!=a.customer()) throw new AccessDeniedException("Own profile required.");
            return;
        }
        if(t.shop==null || t.target<=0) throw new BusinessRuleException("Choose a salon and media destination.");
        if(t.kind==Kind.BARBER || t.kind==Kind.PORTFOLIO) {
            a.member(t.shop,t.target);
            if(lock) a.one("select id from shops where id=? and status not in ('ARCHIVED','SUSPENDED') for update",t.shop);
            a.member(t.shop,t.target);
        } else {
            if(lock) a.lock(t.shop); else a.owner(t.shop);
            if(t.kind==Kind.SERVICE) a.one("select id from shop_services where shop_id=? and id=? and status<>'ARCHIVED'",t.shop,t.target);
            else require(t.shop==t.target);
        }
    }

    private void reviewOwner(Target t,boolean lock,boolean editing) {
        if(lock) a.one("""
            select visit from review_receipts where shop=? and recipient=?
            and visit=(select visit from visit_reviews where media_target=?) for update
            """,t.shop,a.customer(),t.target);
        a.one("""
            select v.id from visit_reviews v join review_receipts r on r.visit=v.visit
            where v.media_target=? and r.shop=? and r.recipient=? and v.visibility<>'DELETED'
            """ + (editing?" and not r.restricted and v.visibility='PUBLISHED' and v.published+interval '48 hours'>clock_timestamp()":"")
            + (lock?" for update of v":""),t.target,t.shop,a.customer());
    }

    // Read only a ready attachment to a current moderation target. Never expose a signed URL.
    byte[] evidence(UUID review,UUID asset) {
        var row=a.one("""
            select m.object_key,m.asset_version from media_assets m
            join visit_reviews v on v.media_target=m.target join review_receipts r on r.visit=v.visit
            where v.id=? and m.id=? and m.kind='REVIEW' and m.state='READY'
              and m.actor=r.recipient and m.shop=r.shop and m.provider=?
              and exists(select from users where id=? and role='ADMIN' and account_status='ACTIVE')
              and (v.visibility in ('HIDDEN','REMOVED') or
                   (v.visibility='PUBLISHED' and exists(
                    select from review_reports where review=v.id and resolved is null)))
            """,review,asset,provider.name(),a.actor());
        return provider.avatar((String)row.get("object_key"),(long)row.get("asset_version"));
    }

    byte[] publishedPhoto(UUID id,String slug) {
        var row=a.one("""
            select m.object_key,m.asset_version from media_assets m
            join visit_reviews v on v.media_target=m.target join review_receipts r on r.visit=v.visit
            join shops s on s.id=r.shop where m.id=? and m.kind='REVIEW' and m.provider=?
            and m.state='READY' and m.actor=r.recipient and m.shop=r.shop
            and s.slug=? and s.status='ACTIVE' and v.visibility='PUBLISHED' and not r.restricted
            """,id,provider.name(),slug);
        return provider.avatar((String)row.get("object_key"),(long)row.get("asset_version"));
    }

    private List<Map<String,Object>> rows(Target t) {
        return a.db.queryForList("""
            select * from media_assets where kind=? and target=? and shop is not distinct from cast(? as bigint)
            and state='READY' order by position,created,id
            """,t.kind.name(),t.target,t.shop);
    }
    private Item item(Map<String,Object> row) {
        var kind=Kind.valueOf((String)row.get("kind"));
        int w=(int)row.get("width"), h=(int)row.get("height");
        Delivery display=kind!=Kind.REVIEW && kind!=Kind.AVATAR && provider.name().equals(row.get("provider"))
            ? provider.delivery((String)row.get("object_key"),(long)row.get("asset_version"),kind.name(),w,h) : null;
        return new Item((UUID)row.get("id"),kind,(long)row.get("target"),w,h,
            display==null ? Map.of() : display.sources(),display);
    }
    private int capacity(Target t) {return t.kind==Kind.REVIEW?3:t.many()?Math.min(40,galleryLimit):1;}

    Library list(Target t) {
        if(t.kind==Kind.REVIEW) reviewOwner(t,false,false); else access(t,false);
        return new Library(provider.enabled(),provider.deliveryEnabled(),maxBytes,maxEdge,maxPixels,capacity(t),rows(t).stream().map(this::item).toList());
    }

    // Called after access(t,true) in both transactions. Keep the same budget
    // locked from the expiry decision until the reservation or READY write commits.
    private void lockReviewBudget(Target t) {
        if(t.kind==Kind.REVIEW) a.db.queryForList("select pg_advisory_xact_lock(?)",-t.shop);
    }

    Ticket authorize(Target t,long size,String format,UUID replace) {
        return tx.execute(status -> {
            access(t,true);
            if(!provider.enabled()) throw new ServiceUnavailableException("Photo uploads are not configured.");
            if(size<1 || size>maxBytes || !FORMATS.contains(format)) throw new BusinessRuleException("Choose a JPEG, PNG or WebP within the upload limit.");
            long actor=a.actor();
            if(a.db.queryForObject("select count(*) from media_assets where actor=? and created>now()-interval '1 hour'",Integer.class,actor)>=grants)
                throw new RateLimitExceededException(3600,"Photo upload limit reached. Try again later.");
            var current=rows(t);
            if(replace!=null) require(current.stream().anyMatch(row->replace.equals(row.get("id"))));
            boolean review=t.kind==Kind.REVIEW;
            // Operational writes already hold the shop lock. Serialize distinct customer receipts
            // within a separate per-salon reservation budget, without locking the booking row.
            lockReviewBudget(t);
            var now=Timestamp.from(clock.instant());
            if(replace!=null) {
                // One live successor shares its original's slot. Finalization requires that original.
                require(!a.exists("select from media_assets where replaces=? and state='PENDING' and expires>?",replace,now));
            } else {
                int reserved=a.db.queryForObject("""
                    select count(*) from media_assets where kind=? and target=? and state='PENDING'
                    and replaces is null and expires>?
                    """,Integer.class,t.kind.name(),t.target,now);
                require(current.size()+reserved<capacity(t));
                if(t.shop!=null) require(a.db.queryForObject("""
                    select count(*) from media_assets where shop=? and (kind='REVIEW')=?
                    and (state='READY' or (state='PENDING' and replaces is null and expires>?))
                    """,Integer.class,t.shop,review,now)<(review?reviewShopLimit:shopLimit));
            }
            UUID id=UUID.randomUUID();
            String object="gg_"+id;
            Instant expiry=clock.instant().plusSeconds(300);
            a.db.update("""
                insert into media_assets(id,provider,object_key,actor,shop,kind,target,state,replaces,expires)
                values(?,?,?,?,?,?,?,'PENDING',?,?)
                """,id,provider.name(),object,actor,t.shop,t.kind.name(),t.target,replace,Timestamp.from(expiry));
            return new Ticket(id,expiry);
        });
    }

    private Map<String,Object> owned(UUID id,boolean lock) {
        return a.one("select * from media_assets where id=? and actor=?"+(lock?" for update":""),id,a.actor());
    }
    private Target target(Map<String,Object> row) {
        return new Target(Kind.valueOf((String)row.get("kind")),(Long)row.get("shop"),(long)row.get("target"));
    }
    private void pending(Map<String,Object> row) {
        require("PENDING".equals(row.get("state")) && provider.name().equals(row.get("provider")) &&
            ((Timestamp)row.get("expires")).toInstant().isAfter(clock.instant()));
    }

    Item finish(UUID id,java.io.InputStream input) {
        var original=owned(id,false);
        Target t=target(original);
        access(t,false);
        if("READY".equals(original.get("state"))) return item(original);
        requireUploads();
        pending(original);
        String key=(String)original.get("object_key");
        // Claim an upload once before decoding. Never expose a reusable provider signature.
        // Never hold a salon lock or DB transaction over the network.
        if(a.db.update("update media_assets set inspections=inspections+1 where id=? and state='PENDING' and inspections=0",id)==0) {
            var latest=owned(id,false);
            if("READY".equals(latest.get("state"))) return item(latest);
            throw new ConflictException("Upload already claimed. Refresh before retrying.");
        }
        try {
            return uploadClaimed(id,t,key,input);
        } catch(RuntimeException failure) {
            retire(id);
            throw failure;
        }
    }

    private void requireUploads() {
        if (!provider.enabled()) throw new ServiceUnavailableException("Photo uploads unavailable.");
    }

    private Item uploadClaimed(UUID id,Target t,String key,java.io.InputStream input) {
        if(!provider.enabled()) throw new ServiceUnavailableException("Photo uploads unavailable.");
        byte[] clean=processor.sanitize(input,(int)maxBytes,maxEdge,maxPixels);
        pending(owned(id,false));
        access(t,false);
        requireUploads();
        var v=provider.upload(key,clean);
        if(!key.equals(v.key()) || !FORMATS.contains(v.format()) || v.version()<1 ||
            v.width()<1 || v.height()<1 || v.width()>maxEdge || v.height()>maxEdge ||
            (long)v.width()*v.height()>maxPixels || v.bytes()<1 || v.bytes()>maxBytes) {
            a.db.update("update media_assets set state='DELETING',retry_at=expires+interval '5 minutes' where id=? and state='PENDING'",id);
            throw new BusinessRuleException(ErrorCode.PHOTO_PROVIDER_INVALID,"Photo failed provider verification or exceeds the size limit.");
        }
        return finalizeUpload(id,t,v);
    }

    private Item finalizeUpload(UUID id,Target t,MediaProvider.Verified v) {
        return tx.execute(status -> {
            access(t,true);
            lockReviewBudget(t);
            var row=owned(id,true);
            if("READY".equals(row.get("state"))) return item(row);
            requireUploads();
            pending(row);
            var current=rows(t);
            int position=current.stream().mapToInt(r->(int)r.get("position")).max().orElse(-1)+1;
            UUID previous=(UUID)row.get("replaces");
            if(previous!=null) {
                var old=current.stream().filter(r->previous.equals(r.get("id"))).findFirst()
                    .orElseThrow(()->new ConflictException("Original photo already changed."));
                position=(int)old.get("position");
                retire(previous);
            } else require(current.size()<capacity(t));
            a.db.update("""
                update media_assets set state='READY',format=?,width=?,height=?,bytes=?,asset_version=?,position=?,updated=now()
                where id=?
                """,v.format(),v.width(),v.height(),v.bytes(),v.version(),position,id);
            return item(owned(id,false));
        });
    }

    private void retire(UUID id) {
        a.db.update("""
            update media_assets set state='DELETING',updated=now(),retry_at=greatest(now(),expires+interval '5 minutes')
            where id=? and state in ('PENDING','READY')
            """,id);
    }

    void remove(UUID id) {
        tx.executeWithoutResult(status -> {
            var row=owned(id,false);
            if(target(row).kind==Kind.REVIEW) reviewOwner(target(row),true,false); else access(target(row),true);
            retire(id);
        });
    }

    void order(Target t,List<UUID> ids) {
        tx.executeWithoutResult(status -> {
            access(t,true);
            var current=rows(t);
            require(t.many() && ids!=null && ids.size()==current.size() && new HashSet<>(ids).size()==ids.size()
                && current.stream().allMatch(row->ids.contains(row.get("id"))));
            for(int i=0;i<ids.size();i++) a.db.update("update media_assets set position=?,updated=now() where id=?",i,ids.get(i));
        });
    }

    byte[] avatar(UUID id) {
        var row=owned(id,false);
        require((target(row).kind==Kind.AVATAR || target(row).kind==Kind.REVIEW) && "READY".equals(row.get("state")) && provider.name().equals(row.get("provider")));
        if(target(row).kind==Kind.REVIEW) reviewOwner(target(row),false,false); else access(target(row),false);
        return provider.avatar((String)row.get("object_key"),(long)row.get("asset_version"));
    }

    public Map<Long,Delivery> covers(List<Long> shops) {
        Map<Long,Delivery> result=new HashMap<>();
        if(!provider.deliveryEnabled() || shops.isEmpty()) return result;
        String placeholders=String.join(",",Collections.nCopies(shops.size(),"?"));
        for(var row:a.db.queryForList("select * from media_assets where state='READY' and kind='COVER' and shop in ("+placeholders+")",shops.toArray()))
            result.put((long)row.get("shop"),item(row).delivery());
        return result;
    }

    List<Item> directory(String slug) {
        if(!provider.deliveryEnabled()) return List.of();
        return a.db.queryForList("""
            select m.* from media_assets m join shops s on s.id=m.shop and s.status='ACTIVE'
            where s.slug=? and m.state='READY' and m.kind<>'AVATAR' and m.provider=?
            and (m.kind in ('COVER','GALLERY') or
                (m.kind='SERVICE' and exists(select from shop_services x where x.shop_id=m.shop and x.id=m.target and x.status='ACTIVE'))
                or (m.kind in ('BARBER','PORTFOLIO') and exists(select from shop_staff t
                    where t.shop_id=m.shop and t.id=m.target and t.user_id=m.actor and t.status='ACTIVE')))
            order by position,created,id
            """,slug,provider.name()).stream().map(this::item)
            .map(i -> i.kind==Kind.COVER || i.kind==Kind.GALLERY
                ? new Item(i.id,i.kind,0,i.width,i.height,i.sources,i.delivery) : i).toList();
    }

    @Scheduled(initialDelayString="${MEDIA_SWEEP_MS:300000}",fixedDelayString="${MEDIA_SWEEP_MS:300000}")
    void scheduleCleanup() {
        if(!provider.cleanupEnabled() || !cleaning.compareAndSet(false,true)) return;
        Thread.startVirtualThread(()->{
            try { clean(); }
            finally { cleaning.set(false); }
        });
    }

    void clean() {
        if (!provider.cleanupEnabled()) return;
        a.db.update("""
            update media_assets m set state='DELETING',updated=now(),retry_at=greatest(now(),expires+interval '5 minutes')
            where (state='PENDING' and expires<=now()) or (state='READY' and (
              exists(select from shops where id=m.shop and status='ARCHIVED')
              or (kind='SERVICE' and not exists(select from shop_services where shop_id=m.shop and id=m.target and status<>'ARCHIVED'))
              or (kind in ('BARBER','PORTFOLIO') and not exists(select from shop_staff where shop_id=m.shop
                  and id=m.target and user_id=m.actor and status<>'ARCHIVED'))))
            """);
        for(int i=0;i<20;i++) {
            var jobs=a.db.queryForList("""
                update media_assets set attempts=attempts+1,retry_at=now()+interval '3 minutes',updated=now()
                where id=(select id from media_assets where state='DELETING' and provider=? and retry_at<=now()
                    order by retry_at limit 1 for update skip locked) returning id,object_key
                """,provider.name());
            if(jobs.isEmpty()) break;
            var job=jobs.getFirst();
            try {
                provider.delete((String)job.get("object_key"));
                a.db.update("update media_assets set state='DELETED',updated=now(),retry_at=null where id=?",job.get("id"));
            } catch(RuntimeException failure) {
                a.db.update("update media_assets set retry_at=now()+interval '1 minute'*least(1440,attempts*attempts) where id=?",job.get("id"));
                org.slf4j.LoggerFactory.getLogger(MediaLibrary.class).warn("Media cleanup deferred for {}",job.get("id"));
            }
        }
    }
}
