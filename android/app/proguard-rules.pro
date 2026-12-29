# Libraries that load classes by name
-keepattributes SourceFile,LineNumberTable,EnclosingMethod,InnerClasses,Signature
-dontobfuscate
-keep class org.eclipse.jgit.internal.JGitText { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
-keep class !org.bouncycastle.jce.provider.X509LDAPCertStoreSpi,org.bouncycastle.jce.provider.** { *; }

# Parts of the Java library that Android does not have and that are not used here
-dontwarn java.lang.management.**
-dontwarn javax.management.**
-dontwarn javax.naming.**
-dontwarn org.ietf.jgss.**
-dontwarn sun.security.x509.X509Key
-dontwarn org.slf4j.impl.**
