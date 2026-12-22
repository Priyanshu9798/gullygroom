alter table gg_visits add unique(shop,id), add foreign key(shop,group_id) references gg_visits(shop,id);
create function visit_group_transition() returns trigger language plpgsql as $$
begin
 if new.source='ONLINE' and old.state<>new.state and new.state in ('DECLINED','PAY','EXPIRED','CONFIRMED','CANCELLED') then
 update gg_visits set state=new.state,reason=new.reason,actor=new.actor,deadline=new.deadline where group_id=new.id and state<>new.state;
 end if;
 return new;
end $$;
create trigger propagate_group after update on gg_visits for each row execute function visit_group_transition();
