-- Real poster images (optional). Filled by TmdbPosterService when TMDB_API_KEY is set, or by an admin.
-- When empty the UI paints a gradient poster from poster_color.
alter table catalog.movie add column poster_url varchar(300);
