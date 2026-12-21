# Security policy

## Reporting a vulnerability

Please report security problems privately through GitHub: on this repository's **Security** tab, choose **Report a
vulnerability**. Don't open a public issue or pull request for them.

A useful report has the JOC version, the driver and backend (Palo, fluxolap, XMLA), the steps or a small proof of
concept, and what it gives an attacker. We answer within a week, agree with you on a date for the fix, and credit you
in the release notes and the advisory unless you would rather not be named.

## Supported versions

Fixes go into the latest release. Older releases get no fixes: update to the latest one.

## What JOC trusts

JOC is a client library: it trusts the program that uses it, and talks to the OLAP server that program names.

- **TLS is verified by default** (`ssl=verify`: the JVM's trust store and the host name). `ssl=trust` accepts any
  certificate for that one connection, as its name says; choosing it is not a vulnerability. A connection that skips
  the check without `ssl=trust`, or a trust-all setting that leaks into the JVM's defaults or into another
  connection, *is* one. The Palo driver has no encrypted connection at all (it refuses `sslPreferred=true`): use
  it only within a network you trust.
- **The OLAP server is trusted with the data it serves, not with the client.** An answer that is cut, wrong or
  malicious should end in an error, never in code execution, unbounded memory, or a request to another host.
- **Credentials** are sent only to the server of the connection they were given for.

## How we check

Every push runs the tests, CodeQL and OSV-Scanner over the Maven dependencies; Dependabot proposes dependency updates.
