# Public Community Badges v1 test vectors

`authority.json`, `grant.jws`, and `withdrawal.jws` were produced using Python
`cryptography` with RSA-2048, SHA-256, PKCS#1 v1.5 and compact JWS serialization.
The one-off test private key was never saved. These files contain only public
material and illustrative profile fingerprints, not production identities.

Both credentials use `iat = 1700000000`. The grant expires at `1700003600`.
Tests pass an explicit clock; the fixtures must not be validated against the
current date as active memberships. Header JSON field order intentionally
differs from the Java emitter to check byte-preserving interoperability.

Run the independent signature/interoperability check with:

```sh
node scripts/check-community-badge-vectors.mjs
```

This checks public test signatures and the declared authority identifier. It is
not an application-level trust decision, a complete protocol validator or a
replacement for the Java lifecycle and Android integration tests.

## Relevo de dispositivo

`rotation/` contiene tarjetas públicas, una solicitud firmada por el sucesor y el
relevo firmado por el predecesor, generados con JCA Java. El reloj de ejemplo es
1700000000; el relevo se autorizó diez segundos después, con cutoff 42. Ambas
claves privadas se generaron solo en memoria y no se guardaron. Node verifica
independientemente ambas firmas. No son identidades de producción.
