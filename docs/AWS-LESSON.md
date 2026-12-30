# AWS lesson: the plan for running FinEdge in the cloud

Written for someone who knows Laravel. Read the [Docker lesson](DOCKER-LESSON.md) and the [CD lesson](CD-LESSON.md) first.

**This is a plan. Nothing has been created in AWS and nothing has been paid.** FinEdge does not need AWS. Section 5 costs credits or money once you run it, so decide first, with section 3 in front of you.

## 1. The services in simple words

| Service | What it is | Compare with | In FinEdge |
|---|---|---|---|
| **EC2** | A rented virtual computer, paid by the second | A Forge server or a DigitalOcean droplet | Runs our Docker containers |
| **EBS** | The disk of that computer. You pay for it even while the computer is off | The droplet's disk | Database and KYC files |
| **IAM** | Who may do what in AWS | Laravel policies and gates, for AWS itself | One role for the server, no stored passwords |
| **S3** | Storage for files, not a disk | `Storage::disk('s3')` | Database backups |
| **CloudWatch** | Measurements, logs and alarms | Pulse plus a log viewer | An alarm when the server is ill |
| **SNS** | Sends one message to everyone who subscribed | An event with many listeners | Emails you when the alarm rings |
| **SQS** | A queue. One worker takes each message | Laravel's `sqs` queue driver | Not used, we have Kafka |
| **ECR** | A private store for Docker images | Private Packagist | Not used, GitHub's registry is free |
| **RDS** | PostgreSQL that AWS looks after: backups, patches, a standby copy | Forge's managed database | Not used at first, see section 6 |

A **region** is a place with data centres. Ours is Mumbai, `ap-south-1`. An **availability zone** is one separate group of data centres inside it.

## 2. The design

```
Your PC: http://localhost:15173
   │  encrypted tunnel (Session Manager), only for people who can log in to your AWS account
   ▼
EC2 server in Mumbai, t3.small, no open ports
   ├─ website ─ backend ─ PostgreSQL, Kafka, Redis     the same Docker Compose files as on your PC
   ├──► S3            a database backup when you ask for one
   └──► CloudWatch ──► SNS ──► email to you
        ▲
GitHub's registry gives the server the images that CI tested
```

Why like this:

- **One server.** Everything together was measured at about 800 MB, so 2 GB is enough on paper. It costs the least and you can explain every part. The price: if the server dies, the bank is offline.
- **No open ports.** Spring Boot 3.5 gets no more free security updates, and the simulation shows one-time codes on the screen. Such an app should not be on the public internet. The tunnel also saves a domain, a certificate and a load balancer.
- **No passwords for AWS on the server.** The server has an IAM **role**. AWS gives it temporary keys that change by themselves.
- **Not the cheaper ARM servers.** `t4g.small` costs half, but our images are built for Intel/AMD (`amd64`) only. Building for both is a later saving.

## 3. What it costs

Mumbai prices from AWS's own price list, read on 30 December 2026, in US dollars without tax. A month is 730 hours.

| Part | Price | Always on, per month | 2 hours a day, per month |
|---|---|---|---|
| EC2 `t3.small`, 2 GB | $0.0224 per hour | $16.35 | $1.34 |
| Public IPv4 address, needed to reach the internet | $0.005 per hour | $3.65 | $0.30 |
| 20 GB disk (gp3) | $0.0912 per GB-month | $1.82 | $1.82 |
| S3, under 1 GB | $0.025 per GB-month | $0.03 | $0.03 |
| One alarm, a few emails | Inside the always-free limits | $0 | $0 |
| Session Manager, IAM, CloudShell | No charge | $0 | $0 |
| **Total** | | **about $22** | **about $3.50** |

**Can it be free? Only while credits last.** [AWS's terms](https://docs.aws.amazon.com/awsaccountbilling/latest/aboutv2/free-tier-plans.html):

- A new account gets $100 in credits and can earn up to $100 more by trying services.
- On the **Free plan** AWS charges you nothing. It ends after 6 months or when the credits are used up, whichever is first.
- **Then the account closes.** AWS keeps the content for 90 days. You get it back only by upgrading to the Paid plan.
- On the **Paid plan** everything beyond the credits goes to your card.
- Accounts made before 15 July 2025 have [older rules](https://aws.amazon.com/blogs/aws/aws-free-tier-update-new-customers-can-get-started-and-explore-aws-with-up-to-200-in-credits/). Yours may be one, so look before you start.
- `t3.small` is on the [list of free-tier types](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/ec2-free-tier-usage.html). `t3.medium` is not.

So $100 in credits lasts about four and a half months always on, or the whole 6 months when you stop the server after use.

**How people get a surprise bill**

| Trap | What we do |
|---|---|
| Forgetting the server | It switches itself off 3 hours after every start |
| A stopped server still has a disk to pay | Delete everything when you finish, section 5, step 8 |
| NAT Gateway, $40.88 a month before any traffic | We don't use one |
| `t3` servers can buy extra CPU by themselves | `CpuCredits=standard` turns that off |
| Believing a budget stops spending | It only sends an email, and hours late |

## 4. Before you create anything (free)

1. Sign in at the AWS console. Open *Billing and Cost Management*, then *Free Tier*. Write down your **plan**, **credits** and **end date**. Stay on the Free plan and do not press *Upgrade*.
2. Turn on **MFA** for the root user (the email you registered with). Root can do everything, like a database superuser.
3. Create an IAM user for daily work with console access, the policy `AdministratorAccess` and MFA. Use root only for billing. A company would give fewer rights.
4. Under *Budgets*, create a monthly cost budget of $5 with an email alert. [Budgets with alerts only are free](https://aws.amazon.com/aws-cost-management/aws-budgets/pricing/).

If the Free plan refuses a step below, stop there and don't upgrade just to get past it.

## 5. The steps, when you decide to do it

**This section uses credits or money from step 3 on.** Sign in as the IAM user, choose the region *Asia Pacific (Mumbai)* and open **CloudShell**, the terminal icon at the top. It is a free terminal in the browser with the AWS tools installed and you logged in, so no access key is ever made.

### Step 1: names and a place for backups

Type this block again whenever CloudShell has started anew. It only sets names.

```bash
export AWS_REGION=ap-south-1 AWS_PAGER=""
account=$(aws sts get-caller-identity --query Account --output text)
bucket="finedge-backup-$account"
```

A bucket name must be unique in the whole world, so it contains your account number.

```bash
aws s3api create-bucket --bucket "$bucket" --create-bucket-configuration LocationConstraint=$AWS_REGION
aws s3api put-public-access-block --bucket "$bucket" --public-access-block-configuration \
  BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
aws s3api put-bucket-lifecycle-configuration --bucket "$bucket" --lifecycle-configuration \
  '{"Rules":[{"ID":"delete-after-30-days","Status":"Enabled","Filter":{"Prefix":"db/"},"Expiration":{"Days":30}}]}'
```

### Step 2: the server's role

The first document says **who** may use the role: EC2. The second says **what** it may do: put files into and read them from one folder of one bucket. It cannot delete a backup, though it could write over one if it knew the name. S3 versioning would close that gap. The AWS policy at the end allows the tunnel.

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

### Step 3: the server (costs start here)

First the script that the server runs once, at its first start. It installs Docker, adds 2 GB of swap and sets the 3-hour limit.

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

A **security group** is a firewall. A new one lets nothing in and everything out, which is what we want.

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

`HttpTokens` and the hop limit of 1 keep the role's temporary keys away from programs inside the containers.

### Step 4: start the bank

Wait about five minutes, then open a terminal on the server. There is no SSH and no key file.

```bash
server=$(aws ec2 describe-instances --query 'Reservations[].Instances[].InstanceId' --output text \
  --filters Name=tag:Name,Values=finedge Name=instance-state-name,Values=pending,running,stopping,stopped)
aws ssm start-session --target "$server"
```

Now you are on the server. Become the user `ubuntu`, because the KYC folder must belong to user number 1000, the one in our image.

```sh
sudo -iu ubuntu
cloud-init status --wait        # must say "done"
git clone https://github.com/LenkaRevanthNaidu/FinEdge-Intelligent-Digital-Banking-Platform. finedge
cd finedge
docker run --rm --user 1000:1000 -v "$PWD":/app -w /app node:22-alpine node scripts/init-env.mjs
docker compose -f docker-compose.yml -f docker-compose.published.yml --profile app up -d --wait
grep BOOTSTRAP_ADMIN .env       # the administrator's login
```

The passwords in this `.env` are new and random. Don't copy the one from your PC. For a fixed version put `FINEDGE_VERSION=sha-...` into `.env`.

### Step 5: open the bank on your PC

The tunnel starts on your PC, so it needs two programs once: the [AWS CLI](https://docs.aws.amazon.com/cli/latest/userguide/getting-started-install.html), 2.32 or newer, and the [Session Manager plugin](https://docs.aws.amazon.com/systems-manager/latest/userguide/session-manager-working-with-install-plugin.html). In PowerShell, with the server's id from step 3:

```powershell
aws login --region ap-south-1     # opens the browser, stores no permanent key
aws ssm start-session --region ap-south-1 --target i-0123456789abcdef0 --document-name AWS-StartPortForwardingSession --parameters "portNumber=5173,localPortNumber=15173"
```

Leave that window open and visit http://localhost:15173. Port 15173 does not disturb the FinEdge on your PC.

### Step 6: an alarm by email

SNS has a **topic** (the subject) and **subscriptions** (who hears about it). Use your own address and press the link in the email you get.

```bash
topic=$(aws sns create-topic --name finedge-alarms --query TopicArn --output text)
aws sns subscribe --topic-arn "$topic" --protocol email --notification-endpoint you@example.com
aws cloudwatch put-metric-alarm --alarm-name finedge-server-ill \
  --namespace AWS/EC2 --metric-name StatusCheckFailed --dimensions Name=InstanceId,Value="$server" \
  --statistic Maximum --period 300 --evaluation-periods 2 --threshold 1 \
  --comparison-operator GreaterThanOrEqualToThreshold --treat-missing-data notBreaching \
  --alarm-actions "$topic"
```

It watches the computer, not the bank. If only the backend crashes, this alarm stays quiet.

### Step 7: backup, stop and start

A backup, on the server as `ubuntu` in the folder `finedge`:

```sh
account=$(aws sts get-caller-identity --query Account --output text)
set -o pipefail      # an error in pg_dump must not look like a good backup
docker compose exec -T postgres sh -c 'pg_dump -U "$POSTGRES_USER" "$POSTGRES_DB"' | gzip \
  | aws s3 cp - "s3://finedge-backup-$account/db/$(date +%F-%H%M).sql.gz"
```

A backup counts only after you have restored it once, into an empty database.

Stop and start, in CloudShell:

```bash
aws ec2 stop-instances --instance-ids "$server"
aws ec2 wait instance-stopped --instance-ids "$server"
aws ec2 start-instances --instance-ids "$server"
```

After a start, run the `docker compose ... up` line of step 4 again. The data is still there.

### Step 8: delete everything

**This also deletes the bank's data and the backups.** Run the block of step 1 and the `server=` line of step 4 first if CloudShell is new.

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

Then check. Both answers must be empty. Look at *Billing* again the next day.

```bash
aws ec2 describe-volumes --query 'Volumes[].VolumeId' --output text
aws ec2 describe-addresses --query 'Addresses[].PublicIp' --output text
```

## 6. How a real bank would do it

This is for interviews. We don't build it.

| Now | Later | Why | Mumbai price per month |
|---|---|---|---|
| Tunnel | Application Load Balancer with HTTPS | Real users, several servers behind it | from $17.45, plus traffic |
| Compose on one server | EKS with our Helm chart, or ECS | A dead server is replaced by itself | $73.00 for the EKS control plane alone |
| PostgreSQL in a container | RDS PostgreSQL, Multi-AZ, with pgvector | Automatic backups and a standby in another zone | about $36 for the smallest with 20 GB |
| Kafka in a container | MSK, two small brokers | Copies of every event | about $72, plus disks |
| Redis in a container | ElastiCache | No care needed | from $14.60 |
| KYC files on disk | S3 | Several backends share them, and disks don't fill up | cents |
| `.env` | Secrets Manager | Access rules, history, rotation | $0.40 per secret |
| Tunnel for one person | Private subnets with NAT Gateway | Servers have no public address | $40.88 each, plus traffic |

Together that is well over $250 a month, which is why it stays a table.

**The code is ready for some of it.** The database address, Kafka and Redis come from environment variables, so RDS needs new settings and no new code. KYC files go through the interface `DocumentStorage`, so S3 needs one new class. That is the idea behind Laravel's `Storage` facade.

**SQS, SNS or Kafka?** SQS gives each message to one worker and then deletes it. SNS copies a message to many receivers. Kafka keeps events in order, and several consumer groups can read them, even again later. FinEdge has three groups, fraud, notifications and mails, reading the same events. On AWS, SNS in front of three SQS queues could do that too, without the replay and without a server to run.

**Deploying from GitHub.** A job after `publish` would ask AWS for temporary keys through **OIDC**: GitHub signs a note saying "this is a run on `main` of this repository", and an IAM role trusts exactly that note. No AWS key is stored in GitHub. Because our repository was created after 15 July 2026, the note [contains id numbers too](https://docs.github.com/en/actions/reference/security/oidc), `repo:OWNER@OWNER-ID/REPO@REPO-ID:ref:refs/heads/main`. Many older tutorials show the form without them, which would not match.

## 7. Laravel to AWS

| Laravel project | AWS |
|---|---|
| Forge creates a droplet | `aws ec2 run-instances` |
| Forge's firewall page | Security group |
| `ssh forge@server` | `aws ssm start-session`, no open port 22 |
| `AWS_ACCESS_KEY_ID` in `.env` | An IAM role, nothing to store |
| `Storage::disk('s3')->put()` | `s3:PutObject` |
| `QUEUE_CONNECTION=sqs` | SQS |
| `php artisan backup:run` | `pg_dump` to S3, or RDS doing it for you |
| Laravel Vapor | Lambda, a different way: no server at all |

## 8. Interview questions

**Have you deployed this to AWS?** Say the truth: "I designed it, priced it and wrote the steps, but I kept it off AWS to avoid cost. It runs in Docker and was tested on Kubernetes." Change this answer once you have done section 5 yourself.

**An IAM user or a role?** A user has long-lived credentials for a person. A role has no password. A person, server or pipeline takes it for a while and gets keys that expire. Programs should use roles.

**What is least privilege in your design?** The server may put and read objects under `db/` in one bucket, and use Session Manager. It cannot delete backups or touch anything else.

**Security group or network ACL?** A security group belongs to a server and is stateful: the answer to an allowed request gets through by itself. A network ACL belongs to a subnet and is stateless, so you need rules for both directions.

**How do you reach a server with no open port?** The agent on it calls out to Systems Manager. My session goes through that connection. IAM decides who may do it, and AWS records who started one.

**EBS or S3?** EBS is a disk for one server in one zone, good for a database. S3 stores whole objects over HTTP in several zones, good for backups and documents.

**Multi-AZ or a read replica?** Multi-AZ keeps a standby that takes over when the main database fails. A read replica answers extra read queries and may be slightly behind. For a ledger you read balances from the main database.

**Does RDS replace your backups?** It makes daily ones and can go back to a point in time. You still have to test restoring.

**How do you control cost?** Small server, switched off after use, no NAT Gateway, a budget alert, and one documented step that deletes everything. A budget only warns.

**What fails first in your design?** The single server. Next would be moving the database to RDS, so that the servers hold no data and can be replaced.

## 9. What was tested and what was not

No AWS account was used, so **no step has run on real AWS yet.**

**Tested on 30 December 2026, for free**

- Every command block for CloudShell in section 5, from the bucket to deleting everything, ran in order without an error against [moto](https://github.com/getmoto/moto), a program that imitates AWS. The lookup of the Ubuntu image and the tunnel were left out. Moto accepts the commands but does not check permissions or start a real server.
- Creating `.env` with the Node.js container as user 1000.
- The backup command: a small PostgreSQL table was saved to the imitated S3 and restored into an empty database.

**Not tested**

- Real AWS: the role's permissions, the tunnel, the email, and what your account's plan allows.
- The first-start script on a real server, including the automatic stop. Only its syntax was checked.
- Whether 2 GB is enough. The 800 MB comes from the Docker measurement on another computer.
- Downloading the published images on a server.
- The PowerShell commands on your PC.
