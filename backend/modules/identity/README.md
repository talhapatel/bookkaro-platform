# identity module

Users, registration, login and JWT tokens.

Same layout as every module - see [docs/CODE_STRUCTURE.md](../../../docs/CODE_STRUCTURE.md).

```
identity-api/
  api/               PUBLIC contract: the only thing other modules may use
      UserDirectory, UserRegistered
identity-core/
  config/            Spring configuration
      IdentityPublicEndpoints
  controller/        REST endpoints
      AuthController
  entity/            JPA entities + enums
      User
  repository/        database access
      UserRepository
  service/           business use cases (start reading here)
      AuthService, UserDirectoryService
  resources/db/migration/identity/   V10_0__identity_schema.sql
```
