# catalog module

Everything a customer browses: cities, cinemas, screens, movies, shows.

Same layout as every module - see [docs/CODE_STRUCTURE.md](../../../docs/CODE_STRUCTURE.md).

```
catalog-api/
  api/               PUBLIC contract: the only thing other modules may use
      CatalogQueries, SeatCategory, ShowCancelled, ShowScheduled
catalog-core/
  config/            Spring configuration
      CatalogCaches, CatalogPublicEndpoints
  controller/        REST endpoints
      CatalogAdminController, CatalogController
  dto/               response records returned by the API
      CatalogViews
  entity/            JPA entities + enums
      Certificate, City, Movie, Screen, ScreenLayoutBuilder, ScreenType, Seat, Show, ShowFormat, Venue
  repository/        database access
      CityRepository, MovieRepository, MovieSpecifications, ScreenRepository, ShowRepository, VenueRepository
  service/           business use cases (start reading here)
      CatalogAdminService, CatalogBrowseService, CatalogQueryService, TmdbPosterService
  resources/db/migration/catalog/   V20_0__catalog_schema.sql, V20_1__movie_poster_url.sql
```
