# llama.cpp upstream record

- Official repository: https://github.com/ggml-org/llama.cpp
- Anonymous mirror used: https://gitcode.com/gh_mirrors/ll/llama.cpp
- Release tag: `v1.1.1`
- Fixed checkout commit: `1579b02545274244eb159d204218d8dfab37baf0`
- Acquired: `2026-12-15 01:02:11 +08:00`
- License: `LICENSE` at the upstream repository root

## Tag verification

At acquisition, `git ls-remote --tags origin` reported tag object
`731c011799cf4944c5655e333ff055c5b6a29902` for `refs/tags/v1.1.1`. Its peeled
reference `refs/tags/v1.1.1^{}` resolved to
`1579b02545274244eb159d204218d8dfab37baf0`, matching the checked-out commit.

The official GitHub host was unreachable from this machine. A Git fetch was
reset and curl timed out with error 28. The GitCode mirror was the available
anonymous source.

## Acquisition commands

The following commands were used from the repository root. Git redirected the
mirror URL to its `.git` endpoint during clone and fetch.

```powershell
git submodule add --depth 1 --name llama.cpp `
  https://gitcode.com/gh_mirrors/ll/llama.cpp `
  rikkahub/ai/src/main/cpp/third_party/llama.cpp
git -C rikkahub/ai/src/main/cpp/third_party/llama.cpp fetch --depth 1 origin `
  1579b02545274244eb159d204218d8dfab37baf0
git -C rikkahub/ai/src/main/cpp/third_party/llama.cpp checkout --detach `
  1579b02545274244eb159d204218d8dfab37baf0
git -C rikkahub/ai/src/main/cpp/third_party/llama.cpp fetch --depth 1 origin `
  tag v1.1.1
git -C rikkahub/ai/src/main/cpp/third_party/llama.cpp show-ref --dereference --tags
git -C . submodule absorbgitdirs -- `
  rikkahub/ai/src/main/cpp/third_party/llama.cpp
git -C . config submodule.llama.cpp.shallow true
```

The tag object was fetched after the pinned commit to verify the tag-to-commit
mapping. The submodule is checked out detached at the pinned commit.

## Size at acquisition

- Checked-out submodule working tree: `203,387,771` bytes (`193.9 MiB`)
- Git pack data: `40,374,189` bytes (`38.5 MiB`)
- Tag and commit: `1579b02545274244eb159d204218d8dfab37baf0`

The working-tree measurement includes checked-out upstream files. The pack
measurement is from the absorbed Git directory under the parent repository's
`.git/modules/llama.cpp`.
