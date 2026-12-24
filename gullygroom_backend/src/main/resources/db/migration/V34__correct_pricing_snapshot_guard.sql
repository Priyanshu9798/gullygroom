create or replace function protect_visit_pricing_snapshot() returns trigger language plpgsql as $$
begin
    if old.pricing_locked and (
        not new.pricing_locked or
        (old.pricing_policy_id,old.pricing_policy_revision,old.pricing_model,old.payment_mode,
        old.service_amount_paise,old.customer_fee_paise,old.commission_paise,old.platform_revenue_paise,
        old.platform_charge_paise,old.customer_total_paise,old.salon_amount_paise,
        old.pricing_customer_allocation_bps,old.pricing_commission_rate_bps,
        old.pricing_commission_minimum_paise,old.pricing_combined_minimum_paise,
        old.pricing_minimum_service_paise,old.price,old.token) is distinct from (
        new.pricing_policy_id,new.pricing_policy_revision,new.pricing_model,new.payment_mode,
        new.service_amount_paise,new.customer_fee_paise,new.commission_paise,new.platform_revenue_paise,
        new.platform_charge_paise,new.customer_total_paise,new.salon_amount_paise,
        new.pricing_customer_allocation_bps,new.pricing_commission_rate_bps,
        new.pricing_commission_minimum_paise,new.pricing_combined_minimum_paise,
        new.pricing_minimum_service_paise,new.price,new.token)
    ) then
        raise exception 'Booking pricing snapshot is immutable' using errcode='23514';
    end if;
    return new;
end $$;
