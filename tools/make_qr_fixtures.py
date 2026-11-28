#!/usr/bin/env python3
"""Writes contract/fixtures/qr.json: QR matrices made by the Python "qrcode" package (pip install qrcode), for QrTest.
Byte mode, error correction L, a fixed mask, the smallest version: the same choices as sa.urtv.doctor.core.Qr."""
import json
import os

import qrcode
import qrcode.util

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TEXTS = [("hello", 0), ("https://tshi-dev.github.io/urtv-doctor/share/#d.abc", 3), ("x" * 150, 5),
         ("D-7K3Q-X9AB " * 30, 2), ("y" * 700, 6), ("z" * 1500, 1)]


def main():
    cases = []
    for text, mask in TEXTS:
        data = qrcode.util.QRData(text.encode(), mode=qrcode.util.MODE_8BIT_BYTE)
        probe = qrcode.QRCode(error_correction=qrcode.constants.ERROR_CORRECT_L, border=0)
        probe.add_data(data)
        probe.make(fit=True)
        q = qrcode.QRCode(version=probe.version, error_correction=qrcode.constants.ERROR_CORRECT_L, mask_pattern=mask, border=0)
        q.add_data(qrcode.util.QRData(text.encode(), mode=qrcode.util.MODE_8BIT_BYTE))
        q.make(fit=False)
        rows = ["".join("1" if c else "0" for c in r) for r in q.get_matrix()]
        cases.append({"text": text, "mask": mask, "version": probe.version, "rows": rows})
    path = os.path.join(ROOT, "contract/fixtures/qr.json")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump({"_note": "made by tools/make_qr_fixtures.py with the Python qrcode package", "cases": cases}, f)


if __name__ == "__main__":
    main()
