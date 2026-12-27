package com.gullygroom.shop;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Component;

@Component
class RatedDiscovery {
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
}
