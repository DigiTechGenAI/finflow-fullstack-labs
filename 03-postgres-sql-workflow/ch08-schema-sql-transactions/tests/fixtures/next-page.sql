-- Fetches the page after (:last_created_at, :last_id) into seen, and moves the cursor to its last row.
create temporary table page as execute history_after(:'account', :'last_created_at', :'last_id', :page_size);
insert into seen select :page_no, id, created_at from page;
select coalesce((select id from page order by created_at, id limit 1), :'last_id') as last_id,
       coalesce((select created_at from page order by created_at, id limit 1), :'last_created_at') as last_created_at \gset
drop table page;
