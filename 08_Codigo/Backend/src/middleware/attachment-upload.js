const multer = require('multer');
const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

const MAX_FILE_SIZE = 10 * 1024 * 1024;

const ALLOWED_TYPES = new Map([
  ['image/jpeg', 'jpg'],
  ['image/png', 'png'],
  ['image/webp', 'webp'],
  ['image/gif', 'gif'],
  ['application/pdf', 'pdf'],
]);

const attachmentsDir = path.resolve(
  process.env.ATTACHMENTS_DIR || '/app/uploads'
);

const temporaryDir = path.join(attachmentsDir, '.tmp');

const storage = multer.diskStorage({
  destination(req, file, callback) {
    fs.mkdir(temporaryDir, { recursive: true, mode: 0o700 }, error => {
      if (error) return callback(error);
      callback(null, temporaryDir);
    });
  },

  filename(req, file, callback) {
    callback(null, crypto.randomUUID());
  },
});

const receiveFile = multer({
  storage,
  limits: {
    fileSize: MAX_FILE_SIZE,
    files: 1,
    fields: 1,
    fieldSize: 40 * 1024,
    parts: 2,
  },
}).single('file');

function cleanOriginalFilename(filename) {
  const basename = path.posix.basename(
    String(filename || '').replace(/\\/g, '/')
  );

  const cleaned = basename
    .replace(/[\u0000-\u001f\u007f]/g, '')
    .trim();

  if (!cleaned || Array.from(cleaned).length > 255) {
    throw new Error('INVALID_ATTACHMENT_FILENAME');
  }

  return cleaned;
}

async function validateUploadedFile(req, res, next) {
  if (!req.file) {
    return next(new Error('ATTACHMENT_REQUIRED'));
  }

  try {
    if (!req.file.size || req.file.size > MAX_FILE_SIZE) {
      throw new Error('INVALID_ATTACHMENT_SIZE');
    }

    const { fileTypeFromFile } = await import('file-type');
    const detected = await fileTypeFromFile(req.file.path);

    if (!detected || !ALLOWED_TYPES.has(detected.mime)) {
      throw new Error('UNSUPPORTED_ATTACHMENT_TYPE');
    }

    const hash = crypto.createHash('sha256');
    await new Promise((resolve, reject) => {
      const stream = fs.createReadStream(req.file.path);
      stream.on('data', chunk => hash.update(chunk));
      stream.on('error', reject);
      stream.on('end', resolve);
    });
    const sha256 = hash.digest('hex');

    req.uploadedAttachment = {
      temporaryPath: req.file.path,
      storageKey: crypto.randomUUID(),
      extension: ALLOWED_TYPES.get(detected.mime),
      originalFilename: cleanOriginalFilename(req.file.originalname),
      mimeType: detected.mime,
      sizeBytes: req.file.size,
      sha256,
    };

    return next();
  } catch (error) {
    await fs.promises.unlink(req.file.path).catch(() => {});
    return next(error);
  }
}

const TEMP_FILE_MAX_AGE_MS = 24 * 60 * 60 * 1000;

async function cleanupAbandonedTemporaryFiles() {
  let entries;

  try {
    entries = await fs.promises.readdir(temporaryDir, { withFileTypes: true });
  } catch (error) {
    if (error.code === 'ENOENT') return 0;
    throw error;
  }

  const cutoff = Date.now() - TEMP_FILE_MAX_AGE_MS;
  let removed = 0;

  for (const entry of entries) {
    if (!entry.isFile()) continue;

    const filePath = path.join(temporaryDir, entry.name);

    try {
      const stats = await fs.promises.lstat(filePath);

      if (!stats.isFile() || stats.mtimeMs >= cutoff) continue;

      await fs.promises.unlink(filePath);
      removed += 1;
    } catch (error) {
      if (error.code === 'ENOENT') continue;
      throw error;
    }
  }

  return removed;
}

function uploadAttachment(req, res, next) {
  receiveFile(req, res, error => {
    if (error) return next(error);
    return validateUploadedFile(req, res, next);
  });
}

module.exports = {
  uploadAttachment,
  cleanupAbandonedTemporaryFiles,
  MAX_FILE_SIZE,
  attachmentsDir,
};
