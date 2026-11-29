#!/usr/bin/env bash
host=kiedywywoz.pl
echo "== chain sent by $host =="
echo | openssl s_client -connect "$host:443" -servername "$host" -showcerts 2>&1 | grep -E "^ *[0-9]+ s:|^ *i:|^ *v:|Verify return code"
echo "== CORS =="
curl -s -m 20 -D - -o /dev/null -X POST -H "Origin: https://regov124356.github.io" --data "token=OkkxhC6b9etJBAq7WTHJ0LhIglO18sip" "https://$host/API/harmo_img/" | grep -i -E "^HTTP|access-control"
