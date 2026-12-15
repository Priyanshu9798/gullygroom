# Storage
~~~mermaid
erDiagram
 users ||--o{ shops : owns
 users o|--o{ shop_staff : works
 shops ||--o{ shop_staff : employs
 shops ||--o{ staff_invitations : sends
 shops ||--o{ shop_chairs : contains
 shops ||--o{ shop_services : lists
 shop_staff ||--o{ staff_services : offers
 shop_services ||--o{ staff_services : assigned
 shop_staff ||--o{ staff_windows : schedules
 shop_staff ||--o{ staff_leaves : requests
 shop_chairs ||--o{ chair_unavailability : blocks
~~~
Composite keys include shop_id for nested references. Store INR in numeric columns. Use ISO weekdays and local times for recurring windows. A dated replacement takes precedence, including explicit time off. Use absolute half-open ranges for leave and downtime. Archived rows retain their IDs.
