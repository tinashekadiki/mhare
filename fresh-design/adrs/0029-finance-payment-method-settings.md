# ADR-0029. Payment method credentials and applicant identity

Author: Tinashe K

Status: Accepted by product direction on 2026-12-29

## Decision

Finance owns the selection of application payment methods and currencies. Only staff with FINANCE_PAYMENT_DEFAULTS_MANAGE may submit merchant settings. The API returns key presence, never credential values. Omitted credentials retain their values. Endpoints, provider enablement and supported currencies stay under deployment control. A missing connector cannot accept keys or payments. Documents stores scanned PNG and JPEG method logos through the S3-compatible storage service.

Use JCA AES-256-GCM with an independent nonce per update and method-specific associated data. Only ciphertext enters Finance records and their Envers history. College provisions a random 32-byte key once on a dedicated external volume, mounted read-only for both Finance workers. Other environments may mount a key at the path configured by EMHARE_PAYMENTS_KEY_FILE. Without a key, credential editing stays disabled. Existing encrypted configuration must authenticate before replacement.

Back up the volume separately from the Finance database. Restore its original key before restoring encrypted settings. A missing or incorrect key must never cause a fallback to different merchant credentials.

The product owner's registered-name rule supersedes the applicant name editing provision in ADR-0018. Applicants retain the ability to correct document readings. Corrections to registered first and last names remain staff-governed. Only LOCAL applicants use a national ID number, and all other applicants use a passport number.
