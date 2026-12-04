FROM amazonlinux:2027@sha256:d871f2e338a5a94dca6b03b9aab3450d1fc12aed88d804f47f69c99e2d50d007

RUN yum update && yum install -y postgresql16 awscli jq

COPY backup.sh /backup.sh

CMD ["/backup.sh"]
