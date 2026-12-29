// The pass-compatible engine. Plain JVM code without Android, so that it can be tested against the
// real pass and gpg on a computer.
plugins { id("org.jetbrains.kotlin.jvm") }

kotlin {
  jvmToolchain(21)
  compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

tasks.withType<JavaCompile>().configureEach { options.release.set(17) }

dependencies {
  api("org.pgpainless:pgpainless-core:2.0.5")
  api(platform("org.bouncycastle:bc-jdk18on-bom:1.87"))
  implementation("org.bouncycastle:bcprov-jdk18on")
  implementation("org.bouncycastle:bcpkix-jdk18on")
  implementation("org.bouncycastle:bcpg-jdk18on")
  // The 5.13 series still gets security fixes and is the last one made for Java 8. Later ones use
  // Java features that Android does not have, or have known vulnerabilities (6.2: CVE-2023-4759).
  implementation("org.eclipse.jgit:org.eclipse.jgit:5.13.5.202508271544-r")
  implementation("com.hierynomus:sshj:0.50.0")
  implementation("org.slf4j:slf4j-api:1.7.36") { version { strictly("1.7.36") } }

  testImplementation("junit:junit:4.13.2")
  testImplementation("org.jetbrains.kotlin:kotlin-test-junit:2.5.0")
  testImplementation("net.i2p.crypto:eddsa:0.3.0")
  testImplementation("org.apache.sshd:sshd-git:2.8.0")
  testImplementation("org.apache.sshd:sshd-core:2.8.0")
}

tasks.test { testLogging { events("passed", "failed", "skipped") } }

// For interop/run.sh, which compares this engine with the real pass and gpg
tasks.register("writeTestClasspath") {
  val classpath: FileCollection = sourceSets.test.get().runtimeClasspath
  val output = layout.buildDirectory.file("test-classpath.txt")
  inputs.files(classpath)
  outputs.file(output)
  doLast { output.get().asFile.writeText(classpath.joinToString(File.pathSeparator)) }
}
