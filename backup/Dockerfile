FROM amazonlinux:2027@sha256:11ff1685c3cd7b2376d724ead5df63a38b82f8af463ad5a85b4c202e7ab1a00a

RUN yum update && yum install -y postgresql16 awscli jq

COPY backup.sh /backup.sh

CMD ["/backup.sh"]
