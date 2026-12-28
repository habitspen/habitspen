# The images CI and the scripts/ runners use as tools. This file is never
# built: CI (.github/workflows/ci.yml) and scripts/tool_images.py read the
# image names from it, by stage name. It is a Dockerfile only so that
# Dependabot (.github/dependabot.yml) keeps these pins current, like every
# other base image. Digests are what is used; the tags are for people.

# The vulnerability scanner (CI's "Build and scan the server images" job).
FROM aquasec/trivy:0.76.2@sha256:8f6bb947dbc528902e11f2f5be52f7b519f6a39d5d148f41166f2040499768fb AS trivy

# nginx as the server runs it: Ubuntu 24.04's nginx is 1.24, so only the
# digest is updated (scripts/test_nginx.py, scripts/test_flood.py; the
# rehearsal's Backblaze-like front in scripts/test_production_stack.py).
FROM nginx:1.24.0@sha256:f6daac2445b0ce70e64d77442ccf62839f3f1b4c24bf6746a857eff014e798c8 AS nginx

# The simulated server and the stand-in for Backblaze B2
# (scripts/test_production_stack.py).
FROM docker:29-dind@sha256:4bbc7223f81db790097c6dea42fb93e05b8fead4f0431fbe6ccaba6e8473201c AS dind
FROM pgsty/minio:RELEASE.2026-08-04T00-00-00Z@sha256:b6bfe7239bfc83fb90d31612d9704d86039dd714f7904b3f1ad68f211e602372 AS minio

# The load test's visitors (scripts/test_load.py, scripts/load/visits.js).
FROM grafana/k6:2.4.0@sha256:d41bb79cd8de5a7ad619b53570e3712633e8bff0937010a5c6c57a4747e7a276 AS k6

# Checks for the workflows (syntax and security), shell scripts and leaked
# secrets (CI's "Workflows, scripts and secrets" job; README.md, "Checks").
FROM rhysd/actionlint:1.7.12@sha256:b1934ee5f1c509618f2508e6eb47ee0d3520686341fec936f3b79331f9315667 AS actionlint
FROM ghcr.io/zizmorcore/zizmor:1.33.1@sha256:ecd3ffe6158de1322e05a044ed43749bee12b1dccb7e1a7859bc6ac4b2a1c516 AS zizmor
FROM koalaman/shellcheck:v0.11.0@sha256:61862eba1fcf09a484ebcc6feea46f1782532571a34ed51fedf90dd25f925a8d AS shellcheck
FROM ghcr.io/gitleaks/gitleaks:v8.30.1@sha256:c00b6bd0aeb3071cbcb79009cb16a60dd9e0a7c60e2be9ab65d25e6bc8abbb7f AS gitleaks
