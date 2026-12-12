# SkorpioNet signing key

`keystore.jks.enc` is the private signing key for the SkorpioNet builds of Termux and its plugins,
encrypted with AES-256 (openssl, PBKDF2, 600000 iterations). It is useless without the passphrase,
which lives only in the `SKORPIO_KEYSTORE_PASSPHRASE` Actions secret and in Paul's password manager.

Every Termux app and plugin on the phone must be signed with this same key.
