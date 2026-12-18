MVN ?= mvn
.PHONY: demo-w1 otel-w1 verify
demo-w1:
	$(MVN) -B -f code/pom.xml -pl agent-app -am test -Dw1.reports="$(CURDIR)/reports/w1"

otel-w1:
	$(MVN) -B -f code/pom.xml -N dependency:copy -Dartifact=io.opentelemetry.javaagent:opentelemetry-javaagent:2.15.0 -DoutputDirectory=target/otel
	echo "7ecffb5fdda5d2e0fd0125abaffa218146a23dc2402d5c7b30cf5a2f2c3ff241  code/target/otel/opentelemetry-javaagent-2.15.0.jar" | shasum -a 256 -c -

verify:
	$(MVN) -B -f code/pom.xml verify
	kubectl kustomize deploy/overlays/w1 > /dev/null

.PHONY: demo-w2
demo-w2: verify otel-w1
	sh code/w2.sh

.PHONY: demo-next regression
demo-next: verify otel-w1
	kubectl kustomize deploy/overlays/next >/dev/null
	sh deploy/local/up.sh
	docker compose -f deploy/local/compose.yaml -f deploy/overlays/next/local.yaml up -d tempo collector
	sh code/next.sh
	python3 code/dual.py
	sh code/regression.sh exercise

regression:
	mvn -B -f code/pom.xml verify
	sh code/regression.sh exercise
