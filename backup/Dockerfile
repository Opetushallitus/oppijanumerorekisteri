FROM amazonlinux:2027@sha256:49ec1c0d3db70af1d0fa79343852e9cc458805f3cb3c589a51d5b29765ad2eb3

RUN yum update && yum install -y postgresql16 awscli jq

COPY backup.sh /backup.sh

CMD ["/backup.sh"]
