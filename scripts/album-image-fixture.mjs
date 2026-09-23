// Disposable image dependency for album HTTP journeys. Never a production server.
import http from "node:http";
import { randomUUID } from "node:crypto";

const pixel = Buffer.from(
  "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aRZkAAAAASUVORK5CYII=",
  "base64",
);
const stored = new Map();

http
  .createServer(async (req, res) => {
    const url = new URL(req.url, "http://127.0.0.1:38081");
    const origin = req.headers.origin;

    if (origin && origin !== "http://127.0.0.1:31303") {
      res.writeHead(403).end();

      return;
    }

    res.setHeader("Access-Control-Allow-Origin", origin ?? "http://127.0.0.1:31303");
    res.setHeader("Access-Control-Allow-Headers", "Content-Type,Authorization");
    res.setHeader("Access-Control-Allow-Methods", "POST,OPTIONS");

    if (req.method === "OPTIONS") {
      res.writeHead(204).end();

      return;
    }

    const json = (body, status = 200) => {
      res.writeHead(status, { "Content-Type": "application/json" }).end(JSON.stringify(body));
    };

    if (url.pathname === "/__fixture") {
      json({ fixture: "semo-album-image-mock" });

      return;
    }
    if (url.pathname === "/upload/temp-file") {
      if (!req.headers.authorization) {
        json({}, 401);

        return;
      }

      for await (const _ of req) {
      }

      json({
        fileName: `temp/files/${randomUUID()}.png`,
        uploadToken: "journey-file",
        originalFileName: "photo.png",
        contentType: "image/png",
        sizeBytes: pixel.length,
        temporary: true,
      });

      return;
    }
    if (req.headers["x-internal-file-token"] !== "test-semo-attachment-token") {
      json({}, 403);

      return;
    }
    if (["/internal/files/content", "/internal/files/preview"].includes(url.pathname)) {
      const file = stored.get(url.searchParams.get("fileName"));

      if (!file) {
        json({}, 404);

        return;
      }

      res.writeHead(200, { "Content-Type": "image/png" }).end(pixel);

      return;
    }
    if (url.pathname === "/internal/files/pending-attachments") {
      json([]);

      return;
    }

    let raw = "";

    for await (const chunk of req) {
      raw += chunk;
    }

    let body = {};

    try {
      body = JSON.parse(raw || "{}");
    } catch {
      json({}, 400);

      return;
    }

    if (url.pathname === "/files/finalize-attachment") {
      const fileName = `${body.targetDir}/${body.fileName.slice("temp/files/".length)}`;

      stored.set(fileName, true);
      json({
        fileName,
        originalFileName: "photo.png",
        contentType: "image/png",
        sizeBytes: pixel.length,
        temporary: false,
        newlyFinalized: true,
      });

      return;
    }
    if (url.pathname === "/internal/files/confirm-attachment") {
      json({});

      return;
    }
    if (url.pathname === "/internal/files/finalized-attachment") {
      stored.delete(url.searchParams.get("fileName"));
      json({});

      return;
    }

    json({}, 404);
  })
  .listen(38081, "127.0.0.1", () => console.log("Disposable album image fixture on 38081"));
