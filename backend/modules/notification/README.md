# notification module

Sends email / SMS / in-app messages when events happen. Never called directly.

Same layout as every module - see [docs/CODE_STRUCTURE.md](../../../docs/CODE_STRUCTURE.md).

```
notification-core/
  channel/           email / SMS / in-app senders
      EmailChannel, InAppChannel, Message, NotificationChannel, SmsChannel
  controller/        REST endpoints
      NotificationController
  entity/            JPA entities + enums
      Notification
  event/             reacts to other modules' events
      NotificationEventHandlers
  repository/        database access
      NotificationRepository
  service/           business use cases (start reading here)
      NotificationDispatcher, NotificationQueryService
  resources/db/migration/notification/   V50_0__notification_schema.sql
```
