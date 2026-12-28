# SONIQRA IA — firma fija

`soniqra.keystore.enc.b64` es la llave de firma de SONIQRA IA **cifrada**
(AES-256-CBC, PBKDF2 600 000 iteraciones). Sin la frase secreta no sirve de nada.

- La frase vive solo como GitHub Secret: `SONIQRA_SIGNING_PASSPHRASE`
  (Settings → Secrets and variables → Actions).
- CI descifra la llave dentro del runner y firma el APK debug siempre con la
  misma llave, para instalar encima sin desinstalar.
- Alias: `soniqra`. Huella SHA-256 del certificado:
  `E3:D8:26:2D:3B:03:2E:2F:A0:84:21:73:2C:AD:AF:2F:03:18:2A:A7:87:76:DA:49:12:8C:AC:7E:AE:69:3B:BD`
- Nunca subas la llave sin cifrar ni la frase al repo. Si se pierde la frase,
  se pierde la firma y habría que desinstalar para cambiar de llave.
