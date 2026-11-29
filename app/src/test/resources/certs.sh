#!/usr/bin/env bash
host=kiedywywoz.pl
echo "== chain sent by $host =="
echo | openssl s_client -connect "$host:443" -servername "$host" -showcerts 2>&1 | grep -E "^ *[0-9]+ s:|^ *i:|^ *v:|Verify return code"
echo | openssl s_client -connect "$host:443" -servername "$host" -showcerts 2>/dev/null | awk '/BEGIN CERTIFICATE/,/END CERTIFICATE/' > /tmp/sent.pem
csplit -s -z -f /tmp/sent- /tmp/sent.pem '/BEGIN CERTIFICATE/' '{*}'
cert=/tmp/sent-00
for level in 1 2 3; do
  url=$(openssl x509 -in "$cert" -noout -ext authorityInfoAccess 2>/dev/null | grep -o 'CA Issuers - URI:[^ ]*' | head -1 | sed 's/CA Issuers - URI://')
  [ -z "$url" ] && break
  echo "== level $level issuer from $url =="
  curl -s -m 20 "$url" -o /tmp/issuer.bin || break
  openssl x509 -inform DER -in /tmp/issuer.bin -out "/tmp/issuer-$level.pem" 2>/dev/null || openssl x509 -in /tmp/issuer.bin -out "/tmp/issuer-$level.pem" || break
  openssl x509 -in "/tmp/issuer-$level.pem" -noout -subject -issuer -dates -fingerprint -sha256
  cat "/tmp/issuer-$level.pem"
  cert="/tmp/issuer-$level.pem"
done
echo "== certificates sent by server =="
cat /tmp/sent.pem
echo "== CORS =="
for origin in https://regov124356.github.io https://harmonogram.mpo.krakow.pl; do
  echo "-- origin $origin, POST streets"
  curl -s -m 20 -D - -o /dev/null -X POST -H "Origin: $origin" --data "token=OkkxhC6b9etJBAq7WTHJ0LhIglO18sip" https://kiedywywoz.pl/API/harmo_img/ | grep -i -E "^HTTP|access-control"
  echo "-- origin $origin, OPTIONS preflight"
  curl -s -m 20 -D - -o /dev/null -X OPTIONS -H "Origin: $origin" -H "Access-Control-Request-Method: POST" https://kiedywywoz.pl/API/harmo_img/ | grep -i -E "^HTTP|access-control"
done
