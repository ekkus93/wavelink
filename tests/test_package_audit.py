import importlib.util
from pathlib import Path
import unittest

spec=importlib.util.spec_from_file_location("package_audit",Path(__file__).parent/"packaging/audit.py")
audit=importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)

class PackageAuditTests(unittest.TestCase):
    def test_apk_no_mic_and_abi_requirements(self):
        names=["lib/arm64-v8a/libopus.so","lib/x86_64/libopus.so"]
        abis=["arm64-v8a","x86_64"]
        self.assertEqual(audit.android_findings("android.permission.BLUETOOTH_CONNECT","",names,abis),[])
        self.assertTrue(audit.android_findings("uses-permission: name='android.permission.RECORD_AUDIO'","",names,abis))
        self.assertTrue(audit.android_findings("","uses-feature: name='android.hardware.microphone'",names,abis))
        self.assertTrue(audit.android_findings("","",names[:1],abis))

    def test_deb_layout_and_privilege(self):
        good=[("./usr/bin/wavelinkd",0o755,True),("./usr/bin/wavelinkctl",0o755,True),
              ("./usr/lib/systemd/user/wavelinkd.service",0o644,True),
              ("./usr/share/applications/wavelink.desktop",0o644,True),
              ("./usr/share/icons/hicolor/scalable/apps/wavelink.svg",0o644,True)]
        self.assertEqual(audit.deb_findings("amd64",good),[])
        self.assertTrue(audit.deb_findings("arm64",good))
        self.assertTrue(audit.deb_findings("amd64",good+[("./usr/bin/unsafe",0o4755,True)]))
        self.assertTrue(audit.deb_findings("amd64",good+[("../escape",0o644,True)]))
        self.assertTrue(audit.deb_findings("amd64",good+[("usr/lib/systemd/system/wavelink.service",0o644,True)]))
        self.assertTrue(audit.deb_findings("amd64",good[:-1]))
