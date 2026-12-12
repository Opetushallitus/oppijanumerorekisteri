FROM amazonlinux:2027@sha256:7ae77813e887b1fabf2cb489d76b5d8f1c1f38a28bb2e8097aea39fd821c6cf4

RUN yum update && yum install -y postgresql16 awscli jq

COPY backup.sh /backup.sh

CMD ["/backup.sh"]
