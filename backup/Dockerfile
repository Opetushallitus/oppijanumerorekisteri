FROM amazonlinux:2027@sha256:a3b7c0c23cfada0d4b8f649aae773488e13263aa6309df093e4e15a8a866fd0b

RUN yum update && yum install -y postgresql16 awscli jq

COPY backup.sh /backup.sh

CMD ["/backup.sh"]
