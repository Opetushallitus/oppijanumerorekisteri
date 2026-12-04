FROM amazonlinux:2027@sha256:220eb20b2105f5602d9a8c0e4c48c01cbe89c061ab6fd76b02dfb015bf8c4814

RUN yum update && yum install -y postgresql16 awscli jq

COPY backup.sh /backup.sh

CMD ["/backup.sh"]
