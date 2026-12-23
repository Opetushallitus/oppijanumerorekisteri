FROM amazonlinux:2027@sha256:8befd268d88e5ee7d32a4284bd38cf024ebdfdb89d709b53e961b0a5b89591d5

RUN yum update && yum install -y postgresql16 awscli jq

COPY backup.sh /backup.sh

CMD ["/backup.sh"]
