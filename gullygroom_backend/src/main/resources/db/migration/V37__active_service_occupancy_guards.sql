create unique index one_active_service_per_staff
    on gg_visits(staff) where state='IN_PROGRESS';
create unique index one_active_service_per_chair
    on gg_visits(chair) where state='IN_PROGRESS';
