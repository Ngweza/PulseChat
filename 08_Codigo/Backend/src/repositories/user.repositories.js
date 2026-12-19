const { pool } = require('../config/database');

async function findByUsername(username) {
  const result = await pool.query(
    `SELECT id, username, password_hash, created_at
     FROM users
     WHERE LOWER(username) = LOWER($1)
     LIMIT 1`,
    [username]
  );

  return result.rows[0] || null;
}

async function createUser(username, passwordHash) {
  const result = await pool.query(
    `INSERT INTO users (username, password_hash)
     VALUES ($1, $2)
     RETURNING id, username, created_at`,
    [username, passwordHash]
  );

  return result.rows[0];
}

async function searchUsers(query, currentUserId) {
  const result = await pool.query(
    `SELECT id, username FROM users
     WHERE id <> $2
       AND LOWER(username) <> LOWER($3)
       AND STRPOS(LOWER(username), LOWER($1)) > 0
     ORDER BY LOWER(username), id
     LIMIT 20`,
    [query, currentUserId, "PulseBot"]
  );
  return result.rows;
}

module.exports = {
  searchUsers,
  findByUsername,
  createUser,
};
