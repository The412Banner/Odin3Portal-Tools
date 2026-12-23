#!/usr/bin/env python3
"""Find the Android common kernel tags that match a device's kernel version.

Usage: find_ack_tag.py <uname -r>     e.g. 5.15.123-android13-8-g94ea6c79c823
Prints the matching tags of kernel/common (same branch, same SUBLEVEL), oldest first.
The first one is the one to build against; tools/check_imports.py then proves the CRCs match.
"""
import base64, functools, re, subprocess, sys, time, urllib.error, urllib.request

REPO = "https://android.googlesource.com/kernel/common"
TIMEOUT = 30
RETRIES = 4

def fetch_sublevel(tag, sleep=time.sleep):
    """SUBLEVEL of a tag's Makefile; retries with backoff (googlesource rate-limits bursts)."""
    url = f"{REPO}/+/refs/tags/{tag}/Makefile?format=TEXT"
    for attempt in range(RETRIES):
        try:
            with urllib.request.urlopen(url, timeout=TIMEOUT) as r:
                text = base64.b64decode(r.read()).decode(errors="replace")
            return int(re.search(r"^SUBLEVEL = (\d+)", text, re.M).group(1))
        except (urllib.error.URLError, TimeoutError) as e:
            if attempt == RETRIES - 1:
                raise SystemExit(f"cannot read {url}: {e}")
            sleep(2 ** attempt * 5)

def parse_release(release):
    """'5.15.123-android13-8-g...' -> ('android13-5.15', 123)"""
    m = re.match(r"(\d+)\.(\d+)\.(\d+)-(android\d+)-", release)
    if not m:
        raise SystemExit(f"not an Android GKI kernel release: {release}")
    major, minor, sub, android = m.groups()
    return f"{android}-{major}.{minor}", int(sub)

def sort_tags(names, branch):
    tags = {n for n in names if re.fullmatch(rf"{re.escape(branch)}-\d{{4}}-\d{{2}}_r\d+", n)}
    return sorted(tags, key=lambda t: (t.rsplit("_r", 1)[0], int(t.rsplit("_r", 1)[1])))

def pick_tags(tags, want, sublevel):
    """Tags (dated, oldest first) whose SUBLEVEL == want. SUBLEVEL only grows over the dated
    tags, so binary-search the first tag >= want, then take the run of equal ones."""
    lo, hi = 0, len(tags) - 1
    while lo < hi:
        mid = (lo + hi) // 2
        if sublevel(tags[mid]) < want: lo = mid + 1
        else: hi = mid
    found = []
    for t in tags[lo:]:
        if sublevel(t) != want:
            break
        found.append(t)
    return found

def main(release):
    branch, want = parse_release(release)
    out = subprocess.run(["git", "ls-remote", "--tags", REPO, f"refs/tags/{branch}-*"],
                         capture_output=True, text=True, timeout=120, check=True).stdout
    tags = sort_tags((l.split("refs/tags/")[1].removesuffix("^{}") for l in out.splitlines()), branch)
    if not tags:
        raise SystemExit(f"no tags for {branch}")
    found = pick_tags(tags, want, functools.lru_cache(maxsize=None)(fetch_sublevel))
    if not found:
        raise SystemExit(f"no {branch} tag has SUBLEVEL {want}")
    print("\n".join(found))

if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    main(sys.argv[1])
