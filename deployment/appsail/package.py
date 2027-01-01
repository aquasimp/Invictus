"""Build matching AppSail and Sites artifacts from a verified Java 21 JAR."""
from argparse import ArgumentParser
from pathlib import Path, PurePosixPath
from shutil import copyfile
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED
import os
import re


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--site", required=True, help="Public HTTPS origin of this Site")
    parser.add_argument("--appsail", required=True, help="Trusted HTTPS origin of the Java service")
    parser.add_argument("--node", type=Path, required=True, help="Extracted Linux x64 Node 24 directory")
    parser.add_argument("--jar", type=Path, default=Path("target/invictus-1.0.0.jar"))
    parser.add_argument("--output", type=Path, default=Path("target/appsail-release"))
    args = parser.parse_args()
    if args.site == args.appsail or not all(re.fullmatch(r"https://[a-z0-9.-]+", url)
                                            for url in (args.site, args.appsail)):
        parser.error("Specify distinct HTTPS origins without trailing slashes")
    digest = os.environ.get("INVICTUS_GATEWAY_DIGEST", "")
    if not re.fullmatch("[a-f0-9]{64}", digest):
        parser.error("Set INVICTUS_GATEWAY_DIGEST to the lowercase SHA-256 fingerprint")
    node = args.node / "bin/node"
    with node.open("rb") as binary:
        header = binary.read(20)
    if header[:6] != b"\x7fELF\x02\x01" or header[18:20] != b"\x3e\x00":
        parser.error("The Node executable must be a Linux x86-64 binary")
    if args.output.exists():
        parser.error("Choose a fresh output directory to avoid mixing releases")
    source = Path(__file__).resolve().parent
    site = args.output / "site"
    prefix = "BOOT-INF/classes/static/"
    with ZipFile(args.jar) as jar:
        storage = jar.read("BOOT-INF/classes/college/invictus/data/SiteStorage.class")
        if storage[6:8] != b"\x00\x41" or prefix + "invictus-ui/controls.js" not in jar.namelist():
            parser.error("Build a Java 21 JAR with the frontend included")
        if any(name.endswith((".db", ".env", ".key", ".log", ".gguf")) for name in jar.namelist()):
            parser.error("Unexpected private file in the JAR")
        for name in jar.namelist():
            if not name.startswith(prefix) or name.endswith("/"):
                continue
            rel = PurePosixPath(name[len(prefix):])
            if rel.is_absolute() or ".." in rel.parts or "\\" in name or ":" in name:
                parser.error("Invalid asset path")
            path = site / "public" / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(jar.read(name))
    worker = (source / "worker.mjs").read_text(encoding="utf-8")
    worker = worker.replace("https://appsail.invalid", args.appsail).replace("https://site.invalid", args.site)
    (site / "worker.mjs").write_text(worker, encoding="utf-8", newline="\n")
    copyfile(source / "build.mjs", site / "build.mjs")
    config = "\n".join([
        "invictus.site.origin=" + args.site,
        "invictus.site.key-digest=" + digest,
        "invictus.node=./node",
        "invictus.oauth.origin=" + args.site,
        "server.servlet.session.cookie.secure=true",
        "server.tomcat.threads.max=24",
        "server.tomcat.threads.min-spare=2",
        "spring.main.banner-mode=off",
        "",
    ])
    upload = args.output / "invictus-appsail.zip"
    with ZipFile(upload, "w", ZIP_DEFLATED) as archive:
        archive.write(args.jar, "invictus-1.0.0.jar")
        archive.writestr("application.properties", config)
        archive.write(args.node / "LICENSE", "NODE-LICENSE.txt")
        executable = ZipInfo("node")
        executable.create_system = 3
        executable.external_attr = 0o100755 << 16
        archive.writestr(executable, node.read_bytes(), compress_type=ZIP_DEFLATED)
    print(f"AppSail upload {upload}\nSites files {site} (preserve the existing preview.jpg)")


if __name__ == "__main__":
    main()
