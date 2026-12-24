import { readFileSync } from "node:fs";
import { createHash, createPublicKey, verify, constants } from "node:crypto";
import assert from "node:assert/strict";

const base = new URL("../src/test/resources/community/", import.meta.url);
const external = process.argv.length > 2;
if (external && process.argv.length !== 4) {
  throw new Error("Usage: node scripts/check-community-badge-vectors.mjs [authority.json credential.jws]");
}
const authority = JSON.parse(readFileSync(external ? process.argv[2] : new URL("authority.json", base), "utf8"));
const der = Buffer.from(authority.spki, "base64url");
assert.equal(authority.id, `cb1-${createHash("sha256").update(der).digest("base64url")}`);
const key = createPublicKey({ key: der, format: "der", type: "spki" });
const files = external ? [process.argv[3]] : [new URL("grant.jws", base), new URL("withdrawal.jws", base)];
for (const file of files) {
  const parts = readFileSync(file, "utf8").trim().split(".");
  assert.equal(parts.length, 3);
  assert.deepEqual(JSON.parse(Buffer.from(parts[0], "base64url").toString("utf8")), {
    alg: "RS256", typ: "community-badge+jwt",
  });
  assert.equal(JSON.parse(Buffer.from(parts[1], "base64url").toString("utf8")).iss, authority.id);
  assert(verify("RSA-SHA256", Buffer.from(`${parts[0]}.${parts[1]}`, "ascii"), {
    key, padding: constants.RSA_PKCS1_PADDING,
  }, Buffer.from(parts[2], "base64url")));
  console.log(`PASS ${file}`);
}

if (!external) {
  const load = (file) => readFileSync(new URL(`rotation/${file}`, base), "utf8").trim();
  const previous = JSON.parse(load("previous.json"));
  const successor = JSON.parse(load("successor.json"));
  const check = (token, card, type) => {
    const der = Buffer.from(card.spki, "base64url");
    assert.equal(card.id, `cb1-${createHash("sha256").update(der).digest("base64url")}`);
    const [header, payload, signature] = token.split(".");
    assert.deepEqual(JSON.parse(Buffer.from(header, "base64url").toString("utf8")), {
      alg: "RS256", typ: type,
    });
    assert(verify("RSA-SHA256", Buffer.from(`${header}.${payload}`, "ascii"), {
      key: createPublicKey({ key: der, format: "der", type: "spki" }),
      padding: constants.RSA_PKCS1_PADDING,
    }, Buffer.from(signature, "base64url")));
    return JSON.parse(Buffer.from(payload, "base64url").toString("utf8"));
  };
  const request = load("request.jws");
  const claims = check(request, successor, "community-badge-migration-request+jwt");
  assert.equal(claims.from, previous.id);
  assert.equal(claims.iss, successor.id);
  assert.deepEqual(JSON.parse(claims.authority), successor);
  const rotation = check(load("rotation.jws"), previous, "community-badge-rotation+jwt");
  assert.equal(rotation.iss, previous.id);
  assert.equal(rotation.request, request);
  assert.equal(rotation.cutoff, 42);
  assert(rotation.iat >= claims.iat && rotation.iat < claims.exp);
  console.log("PASS Java migration request and handover verified independently in Node");
}
