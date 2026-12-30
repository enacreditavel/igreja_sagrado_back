ALTER TABLE users ADD COLUMN parish_role VARCHAR(16) NOT NULL DEFAULT 'USER';

UPDATE users
SET parish_role = 'SUPERUSER'
WHERE id = X'C5617ABAA8AD42C9BB0366E1E15F7CA1'
  AND EXISTS (
    SELECT 1
    FROM user_profiles up
    JOIN profiles p ON p.id = up.profile_id
    JOIN profile_permissions pp ON pp.profile_id = p.id
    JOIN permissions permission ON permission.permission_entity_id = pp.permission_id
    WHERE up.user_id = users.id AND p.name = 'ADMIN' AND permission.name = 'HOMELANDER'
  );
