-- Deleting a comment never lowered its note's count. Set every count to what is really there.
UPDATE posts p
SET comments_count = real.total
FROM (SELECT n.id, COUNT(c.id) AS total
      FROM posts n
      LEFT JOIN comments c ON c.target_type = 'POST' AND c.target_id = n.id
      GROUP BY n.id) AS real
WHERE p.id = real.id AND p.comments_count <> real.total;
