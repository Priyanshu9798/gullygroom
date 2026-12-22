package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import jakarta.validation.constraints.*;
import java.io.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class CatalogService {

    record Item(
        @NotBlank @Size(max = 100) String name,
        @Size(max = 800) String description,
        @NotNull @Pattern(regexp = "HAIR|BEARD|FACE|KIDS|OTHER") String category,
        @NotNull @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal price,
        @Min(5) @Max(240) int duration,
        int buffer,
        boolean featured,
        @Min(0) int displayOrder,
        @NotNull @Pattern(regexp = "ACTIVE|INACTIVE") String status,
        Long version
    ) {}

    private static final String COLUMNS = """
    select id,shop_id,name,description,category,price,duration,buffer,featured,display_order,
    image is not null as has_image,status,version from shop_services where shop_id=?
    """;
    private final SalonAccess access;

    CatalogService(SalonAccess access) {
        this.access = access;
    }

    List<Map<String, Object>> items(long shop) {
        access.owner(shop);
        return access.db.queryForList(COLUMNS + " order by display_order,name", shop);
    }

    Map<String, Object> detail(long shop, long id) {
        access.owner(shop);
        return access.one(COLUMNS + " and id=?", shop, id);
    }

    Map<String, Object> save(long shop, Long id, Item p) {
        access.lock(shop);
        if (id != null && !"ACTIVE".equals(p.status)) access.protectVisits(shop, null, null, id);
        if (!Set.of(0, 5, 10).contains(p.buffer)) throw new BusinessRuleException(
            "Cleanup must be 0, 5 or 10 minutes."
        );
        String name = p.name.strip().replaceAll("\\s+", " ");
        if (id == null) {
            id = access.db.queryForObject(
                """
                insert into shop_services(shop_id,name,description,category,price,duration,buffer,featured,display_order,status)
                values(?,?,?,?,?,?,?,?,?,?) returning id
                """,
                Long.class,
                shop,
                name,
                p.description,
                p.category,
                p.price,
                p.duration,
                p.buffer,
                p.featured,
                p.displayOrder,
                p.status
            );
        } else {
            SalonAccess.changed(
                access.db.update(
                    """
                    update shop_services set name=?,description=?,category=?,price=?,duration=?,buffer=?,featured=?,display_order=?,
                    status=?,updated_at=now(),version=version+1 where shop_id=? and id=? and version=? and status<>'ARCHIVED'
                    """,
                    name,
                    p.description,
                    p.category,
                    p.price,
                    p.duration,
                    p.buffer,
                    p.featured,
                    p.displayOrder,
                    p.status,
                    shop,
                    id,
                    p.version
                )
            );
        }
        return detail(shop, id);
    }

    void archive(long shop, long id, long version) {
        access.lock(shop);
        access.protectVisits(shop, null, null, id);
        SalonAccess.changed(
            access.db.update(
                """
                update shop_services set status='ARCHIVED',archived_at=now(),updated_at=now(),version=version+1
                where shop_id=? and id=? and version=? and status<>'ARCHIVED'
                """,
                shop,
                id,
                version
            )
        );
    }

    // Decode bounded images and re-encode to avoid retaining metadata or serving arbitrary bytes.
    void upload(long shop, long id, long version, byte[] bytes) {
        access.lock(shop);
        if (bytes.length > 1048576) throw new BusinessRuleException("Image exceeds 1 MiB.");
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new BusinessRuleException("Select a JPEG or PNG.");
            var reader = readers.next();
            try {
                reader.setInput(input);
                if (
                    !Set.of("PNG", "JPEG").contains(reader.getFormatName().toUpperCase(Locale.ROOT)) ||
                    reader.getWidth(0) > 1600 ||
                    reader.getHeight(0) > 1600
                ) throw new BusinessRuleException("Use a JPEG or PNG up to 1600 pixels per side.");
                var out = new ByteArrayOutputStream();
                ImageIO.write(reader.read(0), "png", out);
                if (out.size() > 1048576) throw new BusinessRuleException(
                    "Use a smaller photo. PNG limit is 1 MiB."
                );
                SalonAccess.changed(
                    access.db.update(
                        """
                        update shop_services set image=?,updated_at=now(),version=version+1
                        where shop_id=? and id=? and version=? and status<>'ARCHIVED'
                        """,
                        out.toByteArray(),
                        shop,
                        id,
                        version
                    )
                );
            } finally {
                reader.dispose();
            }
        } catch (IOException ex) {
            throw new BusinessRuleException("Invalid image.");
        }
    }
}
