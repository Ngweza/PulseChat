const express = require("express");
const authenticateToken = require("../middleware/auth");
const users = require("../repositories/user.repositories");
const router = express.Router();

router.use(authenticateToken);

router.get("/search", async (req, res) => {
  const q = req.query.q;

  if (typeof q !== "string" || q.trim().length < 3 || q.trim().length > 50) {
    return res.status(400).json({
      error: "A pesquisa deve ter entre 3 e 50 caracteres."
    });
  }

  try {
    const results = await users.searchUsers(q.trim(), req.user.sub);
    return res.json({ users: results });
  } catch (error) {
    console.error("Erro ao pesquisar utilizadores:", error.message);
    return res.status(500).json({
      error: "Nao foi possivel pesquisar utilizadores."
    });
  }
});

module.exports = router;
