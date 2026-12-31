# AWS by commands

The same as section 5 of the [AWS lesson](AWS-LESSON.md), typed instead of clicked. You don't need this file. Use one way or the other, not both, or the names collide.

Run it in CloudShell, the terminal inside the AWS console, or in a bash terminal on your PC after `aws login`. Run the first block again in every new terminal. After the first start, continue with *Start the bank* in the lesson.

## Names

```bash
export AWS_REGION=ap-southeast-2 AWS_PAGER=""
account=$(aws sts get-caller-identity --query Account --output text)
bucket="finedge-backup-$account"
```

## Bucket for backups

```bash
aws s3api create-bucket --bucket "$bucket" --create-bucket-configuration LocationConstraint=$AWS_REGION
aws s3api put-public-access-block --bucket "$bucket" --public-access-block-configuration \
  BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
aws s3api put-bucket-lifecycle-configuration --bucket "$bucket" --lifecycle-configuration \
  '{"Rules":[{"ID":"delete-after-30-days","Status":"Enabled","Filter":{"Prefix":"db/"},"Expiration":{"Days":30}}]}'
```

## Role for the server

```bash
aws iam create-role --role-name finedge-server --assume-role-policy-document \
  '{"Version":"2012-10-17","Statement":[{"Effect":"Allow","Principal":{"Service":"ec2.amazonaws.com"},"Action":"sts:AssumeRole"}]}'
aws iam put-role-policy --role-name finedge-server --policy-name backup --policy-document \
  '{"Version":"2012-10-17","Statement":[{"Effect":"Allow","Action":["s3:PutObject","s3:GetObject"],"Resource":"arn:aws:s3:::'"$bucket"'/db/*"}]}'
aws iam attach-role-policy --role-name finedge-server \
  --policy-arn arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore
aws iam create-instance-profile --instance-profile-name finedge-server
aws iam add-role-to-instance-profile --instance-profile-name finedge-server --role-name finedge-server
```

## First-start script

```bash
cat > first-start.sh <<'SCRIPT'
#!/bin/bash
set -eux
echo '@reboot root /usr/sbin/shutdown -h +180' > /etc/cron.d/finedge-stop
shutdown -h +180
fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile
echo '/swapfile none swap sw 0 0' >> /etc/fstab
apt-get update
apt-get install -y docker.io docker-compose-v2 git
usermod -aG docker ubuntu
snap install aws-cli --classic
SCRIPT
```

## Server. **Costs start here**

```bash
aws ec2 create-security-group --group-name finedge --description "FinEdge: nothing may come in"
image=$(aws ssm get-parameter --query Parameter.Value --output text \
  --name /aws/service/canonical/ubuntu/server/24.04/stable/current/amd64/hvm/ebs-gp3/ami-id)
aws ec2 run-instances --image-id "$image" --instance-type t3.small --security-groups finedge \
  --iam-instance-profile Name=finedge-server --user-data file://first-start.sh \
  --credit-specification CpuCredits=standard \
  --instance-initiated-shutdown-behavior stop \
  --metadata-options HttpTokens=required,HttpPutResponseHopLimit=1 \
  --block-device-mappings 'DeviceName=/dev/sda1,Ebs={VolumeSize=20,VolumeType=gp3,Encrypted=true,DeleteOnTermination=true}' \
  --tag-specifications 'ResourceType=instance,Tags=[{Key=Name,Value=finedge}]' \
  --query 'Instances[0].InstanceId' --output text
```

## Find the server again

```bash
server=$(aws ec2 describe-instances --query 'Reservations[].Instances[].InstanceId' --output text \
  --filters Name=tag:Name,Values=finedge Name=instance-state-name,Values=pending,running,stopping,stopped)
```

## Alarm

```bash
topic=$(aws sns create-topic --name finedge-alarms --query TopicArn --output text)
aws sns subscribe --topic-arn "$topic" --protocol email --notification-endpoint you@example.com
aws cloudwatch put-metric-alarm --alarm-name finedge-server-ill \
  --namespace AWS/EC2 --metric-name StatusCheckFailed --dimensions Name=InstanceId,Value="$server" \
  --statistic Maximum --period 300 --evaluation-periods 2 --threshold 1 \
  --comparison-operator GreaterThanOrEqualToThreshold --treat-missing-data notBreaching \
  --alarm-actions "$topic"
```

## Stop and start

```bash
aws ec2 stop-instances --instance-ids "$server"
aws ec2 wait instance-stopped --instance-ids "$server"
aws ec2 start-instances --instance-ids "$server"
```

## Delete everything, **also the data and the backups**

```bash
aws ec2 terminate-instances --instance-ids "$server"
aws ec2 wait instance-terminated --instance-ids "$server"
aws ec2 delete-security-group --group-name finedge
aws cloudwatch delete-alarms --alarm-names finedge-server-ill
aws sns delete-topic --topic-arn "arn:aws:sns:$AWS_REGION:$account:finedge-alarms"
aws iam remove-role-from-instance-profile --instance-profile-name finedge-server --role-name finedge-server
aws iam delete-instance-profile --instance-profile-name finedge-server
aws iam detach-role-policy --role-name finedge-server \
  --policy-arn arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore
aws iam delete-role-policy --role-name finedge-server --policy-name backup
aws iam delete-role --role-name finedge-server
aws s3 rb "s3://$bucket" --force
```

## Check that nothing is left. Both answers must be empty

```bash
aws ec2 describe-volumes --query 'Volumes[].VolumeId' --output text
aws ec2 describe-addresses --query 'Addresses[].PublicIp' --output text
```
