package com.gullygroom.shop;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Component;

@Component
class RatedDiscovery {
    record Prices(Long startingPricePaise, Long matchingStartingPricePaise) {}
    private static final String ELIGIBLE_PRICE = """
        select x.shop_id,x.name,x.category,(coalesce(f.custom_price,x.price)*100)::bigint price_paise
        from shop_services x
        join staff_services f on f.shop_id=x.shop_id and f.service_id=x.id and f.active
        join shop_staff t on t.shop_id=f.shop_id and t.id=f.staff_id
          and t.status='ACTIVE' and t.bookable
        left join shop_addresses a on a.shop_id=x.shop_id
        join shops s on s.id=x.shop_id and s.status='ACTIVE'
        where x.status='ACTIVE'
          and exists(select 1 from staff_windows w
            left join shop_holidays d on d.shop_id=w.shop_id and w.work_date between d.start_date and d.end_date
            left join shop_business_hours h on h.shop_id=w.shop_id and h.day_of_week=w.weekday and not h.closed
            left join shop_business_intervals bi on bi.business_hour_id=h.id
            where w.shop_id=x.shop_id and w.staff_id=t.id and w.kind='SHIFT'
              and (w.work_date is null or w.work_date >= (now() at time zone coalesce(a.timezone,'Asia/Kolkata'))::date)
              and (case when d.shop_id is not null then not d.closed else bi.start_time is not null end)
              and least(w.ends,coalesce(d.special_close_time,bi.end_time))
                  - greatest(w.starts,coalesce(d.special_open_time,bi.start_time))
                  >= make_interval(mins => coalesce(f.custom_duration,x.duration)+greatest(x.buffer,s.cleanup_floor)))
        """;
    private static final String OPEN_NOW = """
        (exists(select 1 from shop_holidays hd where hd.shop_id=s.id
            and (now() at time zone a.timezone)::date between hd.start_date and hd.end_date
            and not hd.closed and (now() at time zone a.timezone)::time >= hd.special_open_time
            and (now() at time zone a.timezone)::time < hd.special_close_time)
         or (not exists(select 1 from shop_holidays hd where hd.shop_id=s.id
            and (now() at time zone a.timezone)::date between hd.start_date and hd.end_date)
          and exists(select 1 from shop_business_hours bh
            join shop_business_intervals bi on bi.business_hour_id=bh.id
            where bh.shop_id=s.id and bh.day_of_week=extract(isodow from now() at time zone a.timezone)
              and not bh.closed and (now() at time zone a.timezone)::time >= bi.start_time
              and (now() at time zone a.timezone)::time < bi.end_time)))
        """;
    private final NamedParameterJdbcTemplate db;
    private final ShopRepository shops;
    private final int weight,threshold;

    RatedDiscovery(JdbcTemplate jdbc,ShopRepository shops,
                   @Value("${reviews.prior-weight:10}") int weight,
                   @Value("${reviews.minimum-votes:5}") int threshold) {
        db=new NamedParameterJdbcTemplate(jdbc);
        this.shops=shops;
        this.weight=Math.max(weight,1);
        this.threshold=Math.max(threshold,1);
    }

    Map<Long,Map<String,Object>> scores(List<Long> ids) {
        var result=new HashMap<Long,Map<String,Object>>();
        for(var row:db.queryForList("select shop,votes,round(mean,2) average from salon_scores where shop in (:ids)",Map.of("ids",ids))) {
            long id=(Long)row.remove("shop");
            result.put(id,row);
        }
        return result;
    }

    private static String matchingConditions(MapSqlParameterSource args, String serviceName, String category,
            Long minimumPrice, Long maximumPrice) {
        String conditions = "";
        if (serviceName != null) { conditions += " and strpos(lower(name),lower(:serviceName))>0"; args.addValue("serviceName", serviceName); }
        if (category != null) { conditions += " and category=:category"; args.addValue("category", category); }
        if (minimumPrice != null) { conditions += " and price_paise>=:minimumPrice"; args.addValue("minimumPrice", minimumPrice); }
        if (maximumPrice != null) { conditions += " and price_paise<=:maximumPrice"; args.addValue("maximumPrice", maximumPrice); }
        return conditions;
    }

    Map<Long,Prices> prices(List<Long> ids, String serviceName, String category, Long minimumPrice, Long maximumPrice) {
        if (ids.isEmpty()) return Map.of();
        var args = new MapSqlParameterSource("ids", ids);
        String match = matchingConditions(args, serviceName, category, minimumPrice, maximumPrice);
        boolean restricted = serviceName != null || category != null || minimumPrice != null || maximumPrice != null;
        String sql = "with eligible as (" + ELIGIBLE_PRICE + " and x.shop_id in (:ids)) "
            + "select shop_id,min(price_paise) starting_price,"
            + (restricted ? "min(price_paise) filter(where true " + match + ") matching_price " : "null::bigint matching_price ")
            + "from eligible group by shop_id";
        var result = new HashMap<Long,Prices>();
        for (var row : db.queryForList(sql, args)) {
            result.put(((Number) row.get("shop_id")).longValue(),
                new Prices(((Number) row.get("starting_price")).longValue(),
                    row.get("matching_price") == null ? null : ((Number) row.get("matching_price")).longValue()));
        }
        return result;
    }

    Map<Long,String> openStates(List<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        var args = new MapSqlParameterSource("ids", ids);
        String sql = """
            select s.id, case
              when exists(select 1 from shop_holidays hd where hd.shop_id=s.id
                and (now() at time zone a.timezone)::date between hd.start_date and hd.end_date)
                then case when
            """ + OPEN_NOW + """
                 then 'OPEN' else 'CLOSED' end
              when not exists(select 1 from shop_business_hours bh where bh.shop_id=s.id
                and bh.day_of_week=extract(isodow from now() at time zone a.timezone)) then 'UNKNOWN'
              when
            """ + OPEN_NOW + """
                 then 'OPEN' else 'CLOSED' end open_state
            from shops s join shop_addresses a on a.shop_id=s.id where s.id in (:ids)
            """;
        var result = new HashMap<Long,String>();
        for (var row : db.queryForList(sql, args)) result.put(((Number) row.get("id")).longValue(), (String) row.get("open_state"));
        return result;
    }

    Page<ShopRepository.DirectoryRow> page(String city,String locality,ShopType type,String q,String amenity,
                    int minimum,boolean top,Pageable page) {
        var args=new MapSqlParameterSource();
        String where="""
            from shops s join shop_addresses a on a.shop_id=s.id join salon_scores r on r.shop=s.id
            where s.status='ACTIVE' and r.mean>=:minimum
            """;
        args.addValue("minimum",minimum);
        if(city!=null) { where+=" and lower(a.city)=lower(:city)"; args.addValue("city",city); }
        if(locality!=null) { where+=" and lower(a.locality)=lower(:area)"; args.addValue("area",locality); }
        if(type!=null) { where+=" and s.shop_type=:type"; args.addValue("type",type.name()); }
        if(q!=null) { where+=" and lower(s.name) like lower(:term)"; args.addValue("term","%"+q+"%"); }
        if(amenity!=null) {
            where+=" and exists(select from shop_amenities sa join amenities am on am.id=sa.amenity_id where sa.shop_id=s.id and am.active and upper(am.code)=upper(:code))";
            args.addValue("code",amenity);
        }
        if(top) { where+=" and r.votes>=:threshold"; args.addValue("threshold",threshold); }
        String order=top?"""
             order by (r.points+:weight*(select coalesce(sum(g.points)/nullif(sum(g.votes),0),3.0)
              from salon_scores g join shops visible on visible.id=g.shop where visible.status='ACTIVE'))/
              (r.votes+:weight) desc,r.votes desc,r.mean desc,s.id
            """:" order by s.name,s.id";
        args.addValue("weight",weight).addValue("size",page.getPageSize()).addValue("offset",page.getOffset());
        var rows=db.queryForList("select s.id,count(*) over() total "+where+order+" limit :size offset :offset",args);
        // A page beyond the end has no row from which to read the window total.
        long total=rows.isEmpty() && page.getOffset()>0
            ? db.queryForObject("select count(*) "+where,args,Long.class)
            : rows.isEmpty() ? 0 : ((Number)rows.getFirst().get("total")).longValue();
        var ids=rows.stream().map(row->((Number)row.get("id")).longValue()).toList();
        if(ids.isEmpty()) return new PageImpl<>(List.of(),page,total);
        var results=new ArrayList<>(shops.rankedDirectoryRows(ids));
        results.sort(Comparator.comparingInt(row->ids.indexOf(row.getSalon().getId())));
        return new PageImpl<>(results,page,total);
    }

    Page<ShopRepository.DirectoryRow> servicePage(String city, String locality, ShopType type, String q,
            String amenity, int minimum, boolean top, String serviceName, String category, Pageable page) {
        var args = new MapSqlParameterSource();
        String where = """
            from shops s join shop_addresses a on a.shop_id=s.id
            left join salon_scores r on r.shop=s.id
            where s.status='ACTIVE'
              and exists (
                select 1 from shop_services x
                join staff_services f on f.shop_id=x.shop_id and f.service_id=x.id and f.active
                join shop_staff t on t.shop_id=f.shop_id and t.id=f.staff_id
                  and t.status='ACTIVE' and t.bookable
                where x.shop_id=s.id and x.status='ACTIVE'
                  and exists(select 1 from staff_windows w
                    left join shop_holidays d on d.shop_id=w.shop_id and w.work_date between d.start_date and d.end_date
                    left join shop_business_hours h on h.shop_id=w.shop_id and h.day_of_week=w.weekday and not h.closed
                    left join shop_business_intervals bi on bi.business_hour_id=h.id
                    where w.shop_id=s.id and w.staff_id=t.id and w.kind='SHIFT'
                      and (w.work_date is null or w.work_date >= (now() at time zone coalesce(a.timezone,'Asia/Kolkata'))::date)
                      and (case when d.shop_id is not null then not d.closed else bi.start_time is not null end)
                      and least(w.ends,coalesce(d.special_close_time,bi.end_time))
                          - greatest(w.starts,coalesce(d.special_open_time,bi.start_time))
                          >= make_interval(mins => coalesce(f.custom_duration,x.duration)+greatest(x.buffer,s.cleanup_floor)))
              )
            """;
        // Both filters must constrain the same eligible service and staff assignment.
        String servicePredicate = "where x.shop_id=s.id and x.status='ACTIVE'";
        if (serviceName != null) { servicePredicate += " and strpos(lower(x.name),lower(:serviceName))>0"; args.addValue("serviceName", serviceName); }
        if (category != null) { servicePredicate += " and x.category=:category"; args.addValue("category", category); }
        where = where.replace("where x.shop_id=s.id and x.status='ACTIVE'", servicePredicate);
        if (minimum > 0) { where += " and r.mean>=:minimum"; args.addValue("minimum", minimum); }
        if (city != null) { where += " and lower(a.city)=lower(:city)"; args.addValue("city", city); }
        if (locality != null) { where += " and lower(a.locality)=lower(:area)"; args.addValue("area", locality); }
        if (type != null) { where += " and s.shop_type=:type"; args.addValue("type", type.name()); }
        if (q != null) { where += " and lower(s.name) like lower(:term)"; args.addValue("term", "%"+q+"%"); }
        if (amenity != null) {
            where += " and exists(select 1 from shop_amenities sa join amenities am on am.id=sa.amenity_id where sa.shop_id=s.id and am.active and upper(am.code)=upper(:code))";
            args.addValue("code", amenity);
        }
        if (top) { where += " and r.votes>=:threshold"; args.addValue("threshold", threshold); }
        String order = top ? """
             order by (r.points+:weight*(select coalesce(sum(g.points)/nullif(sum(g.votes),0),3.0)
              from salon_scores g join shops visible on visible.id=g.shop where visible.status='ACTIVE'))/
              (r.votes+:weight) desc,r.votes desc,r.mean desc,s.id
            """ : " order by s.name,s.id";
        args.addValue("weight", weight).addValue("size", page.getPageSize()).addValue("offset", page.getOffset());
        var rows = db.queryForList("select s.id,count(*) over() total "+where+order+" limit :size offset :offset", args);
        long total = rows.isEmpty() && page.getOffset()>0
            ? db.queryForObject("select count(*) "+where,args,Long.class)
            : rows.isEmpty() ? 0 : ((Number)rows.getFirst().get("total")).longValue();
        var ids = rows.stream().map(row -> ((Number)row.get("id")).longValue()).toList();
        if (ids.isEmpty()) return new PageImpl<>(List.of(),page,total);
        var results = new ArrayList<>(shops.rankedDirectoryRows(ids));
        results.sort(Comparator.comparingInt(row -> ids.indexOf(row.getSalon().getId())));
        return new PageImpl<>(results,page,total);
    }

    Page<ShopRepository.DirectoryRow> advancedPage(String city, String locality, ShopType type, String q,
            String amenity, int minimum, boolean top, String serviceName, String category,
            Long minimumPrice, Long maximumPrice, String priceSort, boolean openNow, Pageable page) {
        var args = new MapSqlParameterSource();
        String match = matchingConditions(args, serviceName, category, minimumPrice, maximumPrice);
        String cte = "with eligible as (" + ELIGIBLE_PRICE + "), matched as ("
            + "select shop_id,min(price_paise) minimum_price from eligible where true " + match
            + " group by shop_id) ";
        String where = """
            from shops s join shop_addresses a on a.shop_id=s.id
            left join salon_scores r on r.shop=s.id
            left join matched m on m.shop_id=s.id
            where s.status='ACTIVE'
            """;
        if (serviceName != null || category != null || minimumPrice != null || maximumPrice != null)
            where += " and m.shop_id is not null";
        if (openNow) where += " and " + OPEN_NOW;
        if (minimum > 0) { where += " and r.mean>=:minimum"; args.addValue("minimum", minimum); }
        if (city != null) { where += " and lower(a.city)=lower(:city)"; args.addValue("city", city); }
        if (locality != null) { where += " and lower(a.locality)=lower(:area)"; args.addValue("area", locality); }
        if (type != null) { where += " and s.shop_type=:type"; args.addValue("type", type.name()); }
        if (q != null) { where += " and lower(s.name) like lower(:term)"; args.addValue("term", "%"+q+"%"); }
        if (amenity != null) {
            where += " and exists(select 1 from shop_amenities sa join amenities am on am.id=sa.amenity_id where sa.shop_id=s.id and am.active and upper(am.code)=upper(:code))";
            args.addValue("code", amenity);
        }
        if (top) { where += " and r.votes>=:threshold"; args.addValue("threshold", threshold); }
        // Explicit price order takes precedence over rated ranking; topRated still applies its vote threshold.
        String order = priceSort != null
            ? " order by m.minimum_price " + (priceSort.equals("PRICE_ASC") ? "asc" : "desc") + " nulls last,s.id"
            : top ? """
                 order by (r.points+:weight*(select coalesce(sum(g.points)/nullif(sum(g.votes),0),3.0)
                  from salon_scores g join shops visible on visible.id=g.shop where visible.status='ACTIVE'))/
                  (r.votes+:weight) desc,r.votes desc,r.mean desc,s.id
                """ : " order by s.name,s.id";
        args.addValue("weight", weight).addValue("size", page.getPageSize()).addValue("offset", page.getOffset());
        var rows = db.queryForList(cte + "select s.id,count(*) over() total " + where + order
            + " limit :size offset :offset", args);
        long total = rows.isEmpty() && page.getOffset()>0
            ? db.queryForObject(cte + "select count(*) " + where,args,Long.class)
            : rows.isEmpty() ? 0 : ((Number) rows.getFirst().get("total")).longValue();
        var ids = rows.stream().map(row -> ((Number)row.get("id")).longValue()).toList();
        if (ids.isEmpty()) return new PageImpl<>(List.of(),page,total);
        var results = new ArrayList<>(shops.rankedDirectoryRows(ids));
        results.sort(Comparator.comparingInt(row -> ids.indexOf(row.getSalon().getId())));
        return new PageImpl<>(results,page,total);
    }
}
