FROM amazonlinux:2027@sha256:4a964e48cad3eb22eef346e0c7f38c572f7fa3ba84400f757f3ad9b44c54e1ff

RUN yum update && yum install -y postgresql16 awscli jq

COPY backup.sh /backup.sh

CMD ["/backup.sh"]
