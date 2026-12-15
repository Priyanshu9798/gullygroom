# Implementation plan

1. Add additive V4 resources and scoped JDBC access alongside existing JPA. Test constraints with PostgreSQL.
2. Separate optional login membership from the professional profile. Serialize invite redemption and shop mutations. Use a database-backed invitation throttle independent of Redis.
3. Add chairs, service catalogue, pricing overrides and resource time calculation.
4. Store weekly and special day windows, approved leave and chair downtime. Recheck current shop hours on every eligibility request.
5. Expose safe projections, integrate existing workspaces, test and document release gates. No appointments or payments.
