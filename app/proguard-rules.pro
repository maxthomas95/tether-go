# Release builds shrink and optimize with R8. The source is public, so renaming
# classes hides nothing; keep real names so a tester's logcat stack trace reads
# without a mapping file.
-dontobfuscate

# TetherApp's BcEd25519Provider names BouncyCastle's Ed25519 SPIs as strings,
# and the JCA instantiates them reflectively. R8 cannot see that use; without
# this rule SSH host-key verification fails ("No installed provider supports
# this key").
-keep class org.bouncycastle.jcajce.provider.asymmetric.edec.KeyFactorySpi$Ed25519 { <init>(); }
-keep class org.bouncycastle.jcajce.provider.asymmetric.edec.SignatureSpi$Ed25519 { <init>(); }
-keep class org.bouncycastle.jcajce.provider.asymmetric.edec.KeyPairGeneratorSpi$Ed25519 { <init>(); }

# Keep app-specific rules here as executable behavior lands.
