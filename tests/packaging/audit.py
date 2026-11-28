"""Offline package gates for Phase 1. No installation, execution, or hardware claims."""
import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import re
import subprocess
import tarfile
import zipfile

def sha256(path):
    digest=hashlib.sha256()
    with open(path,"rb") as stream:
        for block in iter(lambda:stream.read(1024*1024),b""):
            digest.update(block)
    return digest.hexdigest()

def run(*args):
    return subprocess.run(args,check=True,capture_output=True,text=True,timeout=60).stdout

def android_findings(permissions,badging,names,abis):
    issues=[]
    if re.search(r"\bandroid\.permission\.(?:RECORD_AUDIO|CAPTURE_AUDIO_OUTPUT|CAPTURE_MEDIA_OUTPUT|CAPTURE_VOICE_COMMUNICATION_OUTPUT|MODIFY_AUDIO_ROUTING)\b",permissions):
        issues.append("Phase 1 microphone/capture/privileged audio permission")
    if re.search(r"uses-feature(?:-required)?:\s+name='android\.hardware\.microphone'",badging):
        issues.append("Phase 1 declares required microphone feature")
    for abi in abis:
        if not any(n.startswith("lib/"+abi+"/") and n.endswith(".so") for n in names):
            issues.append("Missing native library ABI: "+abi)
    return issues

def deb_findings(architecture,entries):
    issues=[]
    if architecture!="amd64":
        issues.append("Expected amd64 Debian artifact")
    paths=set()
    for name,mode,is_file in entries:
        p=PurePosixPath(name)
        if p.is_absolute() or ".." in p.parts:
            issues.append("Unsafe archive path: "+name)
            continue
        path=str(p)
        paths.add(path)
        if is_file and mode&0o6000:
            issues.append("Privileged setuid/setgid file: "+path)
        if path.startswith(("usr/lib/systemd/system/","lib/systemd/system/","etc/systemd/system/")) and "wavelink" in p.name.lower():
            issues.append("Unexpected system-wide WaveLink service: "+path)
    for binary in ("wavelinkd","wavelinkctl"):
        if "usr/bin/"+binary not in paths:
            issues.append("Missing executable path: usr/bin/"+binary)
    if not any(p.startswith(("usr/lib/systemd/user/","lib/systemd/user/")) and p.endswith(".service") and "wavelink" in p for p in paths):
        issues.append("Missing per-user WaveLink service")
    if not any(p.startswith("usr/share/applications/") and p.endswith(".desktop") for p in paths):
        issues.append("Missing desktop launcher")
    if not any(p.startswith(("usr/share/icons/","usr/share/pixmaps/")) and p.endswith((".svg",".png")) for p in paths):
        issues.append("Missing application icon")
    return issues

def audit_apk(path,aapt,apksigner,abis):
    permissions=run(aapt,"dump","permissions",str(path))
    badging=run(aapt,"dump","badging",str(path))
    with zipfile.ZipFile(path) as z:
        issues=android_findings(permissions,badging,z.namelist(),abis)
    try:
        run(apksigner,"verify",str(path))
    except subprocess.CalledProcessError:
        issues.append("APK signature verification failed")
    return issues

def audit_deb(path):
    architecture=run("dpkg-deb","--field",str(path),"Architecture").strip()
    proc=subprocess.Popen(["dpkg-deb","--fsys-tarfile",str(path)],stdout=subprocess.PIPE,stderr=subprocess.DEVNULL)
    try:
        with tarfile.open(fileobj=proc.stdout,mode="r|") as archive:
            entries=[(m.name,m.mode,m.isfile()) for m in archive]
        proc.stdout.close()
        if proc.wait(timeout=60):
            raise ValueError("Unable to read Debian filesystem archive")
    finally:
        if proc.poll() is None:
            proc.kill()
            proc.wait()
    return deb_findings(architecture,entries)

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("--apk",type=Path)
    parser.add_argument("--deb",type=Path)
    parser.add_argument("--android-sha")
    parser.add_argument("--linux-sha")
    parser.add_argument("--aapt",default=os.environ.get("AAPT2","aapt2"))
    parser.add_argument("--apksigner",default=os.environ.get("APKSIGNER","apksigner"))
    parser.add_argument("--abi",action="append")
    parser.add_argument("--output",type=Path,required=True)
    args=parser.parse_args()
    if not (args.apk or args.deb):
        parser.error("provide at least one package")
    result={"schema_version":1,"scope":"offline package inspection only; source SHA supplied by caller, not proven by inspection","artifacts":[]}
    for kind,path,sha in (("apk",args.apk,args.android_sha),("deb",args.deb,args.linux_sha)):
        if path is None:
            continue
        if sha is None or not re.fullmatch("[0-9a-f]{40}",sha):
            parser.error("provide exact source SHA for "+kind)
        row={"kind":kind,"name":path.name,"source_sha":sha,"sha256":None,"issues":[]}
        try:
            row["sha256"]=sha256(path)
            row["issues"]=audit_apk(path,args.aapt,args.apksigner,args.abi or ["arm64-v8a","x86_64"]) if kind=="apk" else audit_deb(path)
        except (OSError,ValueError,subprocess.SubprocessError,tarfile.TarError,zipfile.BadZipFile) as e:
            row["issues"].append("Audit could not complete: "+str(e))
        row["passed"]=not row["issues"]
        result["artifacts"].append(row)
    args.output.parent.mkdir(parents=True,exist_ok=True)
    args.output.write_text(json.dumps(result,indent=2)+"\n")
    return 0 if all(r["passed"] for r in result["artifacts"]) else 1

if __name__=="__main__":
    raise SystemExit(main())
