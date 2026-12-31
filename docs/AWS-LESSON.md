# AWS lesson: running FinEdge in the cloud

Written for someone who knows Laravel. Read the [Docker lesson](DOCKER-LESSON.md) and the [CD lesson](CD-LESSON.md) first.

**State on 31 December 2026:** the [live demo](https://finedge-revanth.duckdns.org) runs on AWS.

| Part | State |
|---|---|
| EC2 server, security group, IAM role, Session Manager | In use |
| Public address with an Elastic IP and HTTPS through Caddy (section 6) | In use, day and night |
| S3 | First backup made by hand, not yet restored as a test |
| CloudWatch alarm with SNS email | Not finished |
| SQS, ECR, RDS | Not used, explained here only |

FinEdge does not need AWS. Section 5 uses credits or money, so read section 3 first if you want to repeat it.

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
| **RDS** | PostgreSQL that AWS looks after: backups, patches, a standby copy | Forge's managed database | Not used at first, see section 7 |

A **region** is a place with data centres. Ours is Sydney, `ap-southeast-2`, because AWS tied your account to it. An **availability zone** is one separate group of data centres inside it.

## 2. The design

```
Your PC: http://localhost:15173
   │  encrypted tunnel (Session Manager), only for people who can log in to your AWS account
   ▼
EC2 server in Sydney, t3.small, no open ports
   ├─ website ─ backend ─ PostgreSQL, Kafka, Redis     the same Docker Compose files as on your PC
   ├──► S3            a database backup when you ask for one
   └──► CloudWatch ──► SNS ──► email to you
        ▲
GitHub's registry gives the server the images that CI tested
```

Why like this:

- **One server.** Everything together was measured at about 800 MB, so 2 GB is enough on paper. It costs the least and you can explain every part. The price: if the server dies, the bank is offline.
- **No open ports at first.** The tunnel lets you test the server before anybody else can reach it. Section 6 shows how the same server became public.
- **No passwords for AWS on the server.** The server has an IAM **role**. AWS gives it temporary keys that change by themselves.
- **Not the cheaper ARM servers.** `t4g.small` costs 20% less, but our images are built for Intel/AMD (`amd64`) only.

## 3. What it costs

Sydney prices from AWS's own price list, read on 30 December 2026, in US dollars without tax. A month is 730 hours.

| Part | Price | Always on, per month | 2 hours a day, per month |
|---|---|---|---|
| EC2 `t3.small`, 2 GB | $0.0264 per hour | $19.27 | $1.58 |
| Public IPv4 address, needed to reach the internet | $0.005 per hour | $3.65 | $0.30 |
| 20 GB disk (gp3) | $0.096 per GB-month | $1.92 | $1.92 |
| S3, under 1 GB | $0.025 per GB-month | $0.03 | $0.03 |
| One alarm, a few emails | Inside the always-free limits | $0 | $0 |
| Session Manager, IAM | No charge | $0 | $0 |
| **Total** | | **about $25** | **about $4** |

**How long do your $94.29 last?** Always on, about 115 days, so they run out before the 140 days do. At 2 hours a day you use about $18 in the whole 140 days.

**Can it cost you money?** Not on the Free plan. [AWS's terms](https://docs.aws.amazon.com/awsaccountbilling/latest/aboutv2/free-tier-plans.html):

- AWS charges nothing until you upgrade to the Paid plan yourself.
- The plan ends when the credits are used up or on the last day, whichever is first. **Then the account closes.**
- AWS keeps the content for 90 days. You get it back only by upgrading. So keep your own copy of anything important.
- `t3.small` is on the [list of free-tier types](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/ec2-free-tier-usage.html). `t3.medium` is not.

**How people lose credits, or get a surprise bill on the Paid plan**

| Trap | What we do |
|---|---|
| Forgetting the server | It switches itself off 3 hours after every start |
| A stopped server still has a disk to pay | Delete everything when you finish, section 5, step 8 |
| NAT Gateway, $43.07 a month before any traffic | We don't use one |
| `t3` servers can buy extra CPU by themselves | *Standard* in step 3 turns that off |
| Believing a budget stops spending | It only sends an email, and hours late |

## 4. Your account

You have the account type that AWS calls **Sign up for AWS (new)**, on the Free plan. On 30 December 2026 it had $94.29 in credits and 140 days, until 17 May 2027. AWS's own pages say what it can do:

| Question | Answer |
|---|---|
| Which region? | Only Sydney, `ap-southeast-2`. It was fixed at sign-up, and [changing your address does not change it](https://docs.aws.amazon.com/accounts/latest/reference/project-regions.html) |
| Are EC2, S3, IAM, Systems Manager, CloudWatch, SNS and Budgets allowed? | Yes, all are [on the list for the free tier](https://docs.aws.amazon.com/accounts/latest/reference/supported-services-sign-up-new.html) |
| Can I make an IAM user who signs in to the console? | No. [AWS's rules for this account](https://docs.aws.amazon.com/accounts/latest/reference/scps-and-rcps-for-projects.html) block passwords for IAM users, and IAM groups too |
| Can the server have a role? | Yes, nothing we need is on the blocked list |
| Do I need to upgrade or press *Explore advanced features*? | No. Don't. Advanced features need the Paid plan, and [they cannot be switched off again](https://docs.aws.amazon.com/accounts/latest/reference/activate-advanced-features.html) |

So you sign in the way you signed up, with your **AWS Builder ID**. That login is the administrator. An IAM user is not needed. If you made one, delete it, above all if it has an access key.

**Do these first, they are free**

1. In [AWS Settings](https://settings.aws.com), turn on **MFA** for your login.
2. In the console, open *Billing and Cost Management*, *Budgets*, and create a monthly cost budget of $5 with an email alert. Leave **credits out** of the calculation if the form offers it. With credits counted, your cost looks like $0 until they are gone.
3. Look at the credits and the days left once a week.

**"Your account verification is in progress"** is AWS checking a new account. It may take two days. It appeared in CloudShell, which we don't need, but creating a server may be refused for the same reason. If it stays longer, open a case under *Support*, type *Account and billing*, which is free.

## 5. The steps, when you decide to do it

**This section uses credits from step 3 on.** You click in the AWS console. No CloudShell is needed. AWS changes its pages now and then, so a button may have a slightly different name. If you prefer typing, [AWS-COMMANDS.md](AWS-COMMANDS.md) does the same.

First look at the top right of the console. It must say **Sydney**. To open a service, type its name into the search field.

### Step 1: a place for backups (S3)

1. *S3*, **Create bucket**. Name: `finedge-backup-` plus your 12-digit account number, because the name must be unique in the whole world.
2. Leave the rest as it is. *Block all public access* must stay **on**. Create it.
3. Open the bucket, *Management*, **Create lifecycle rule**: name `delete-after-30-days`, prefix `db/`, action *Expire current versions of objects*, 30 days. Old backups then delete themselves.

### Step 2: the server's role (IAM)

1. *IAM*, *Roles*, **Create role**. Trusted entity: *AWS service*. Use case: *EC2*. This says **who** may use the role.
2. Tick the policy `AmazonSSMManagedInstanceCore`. It allows the tunnel. Next.
3. Name: `finedge-server`. Create it.
4. Open the new role, *Add permissions*, *Create inline policy*, *JSON*. Paste this with your bucket's name and call it `backup`. It says **what** the role may do.

```json
{
  "Version": "2012-10-17",
  "Statement": [{
    "Effect": "Allow",
    "Action": ["s3:PutObject", "s3:GetObject"],
    "Resource": "arn:aws:s3:::finedge-backup-YOUR-ACCOUNT-NUMBER/db/*"
  }]
}
```

The server can put files into one folder of one bucket and read them. It cannot delete a backup, though it could write over one if it knew the name. S3 versioning would close that gap.

### Step 3: the server (EC2, costs start here)

*EC2*, **Launch instance**:

| Field | Choose | Why |
|---|---|---|
| Name | `finedge` | |
| Image | Ubuntu Server 24.04 LTS, **64-bit (x86)** | Our Docker images are not built for ARM |
| Instance type | `t3.small` | 2 GB of memory |
| Key pair | *Proceed without a key pair* | We don't use SSH |
| Network settings | *Create security group*, and **remove the tick at "Allow SSH traffic"**. Leave HTTP and HTTPS off | A security group is a firewall. Now nothing can come in |
| Storage | 20 GiB, gp3 | |

Open **Advanced details**:

| Field | Choose | Why |
|---|---|---|
| IAM instance profile | `finedge-server` | The role from step 2 |
| Shutdown behavior | *Stop* | *Terminate* would delete the server when it switches itself off |
| Credit specification | *Standard* | *Unlimited* can cost extra |
| Metadata version | *V2 only* | Together with the next line it keeps the role's keys away from the containers |
| Metadata response hop limit | `1` | |
| User data | The script below | Runs once, at the first start |

```sh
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
```

It installs Docker, adds 2 GB of swap and switches the server off 3 hours after every start. Check the *Summary* on the right, 1 instance and `t3.small`, then press **Launch instance**.

### Step 4: start the bank

Wait about five minutes. Select the server, press **Connect**, choose the tab *Session Manager* and press **Connect**. A terminal opens in the browser.

If the tab says the server is not connected, wait a little longer. If it stays so, the role is missing: *Actions*, *Security*, *Modify IAM role*.

Become the user `ubuntu`, because the KYC folder must belong to user number 1000, the one in our image.

```sh
sudo -iu ubuntu
cloud-init status --wait        # must say "done"
git clone https://github.com/LenkaRevanthNaidu/FinEdge-Intelligent-Digital-Banking-Platform finedge
cd finedge
docker run --rm --user 1000:1000 -v "$PWD":/app -w /app node:22-alpine node scripts/init-env.mjs
echo 'WEBSITE_URL=http://localhost:15173' >> .env      # for the link in "forgot password" mails
docker compose -f docker-compose.yml -f docker-compose.published.yml --profile app up -d --wait
grep BOOTSTRAP_ADMIN .env       # the administrator's login
```

The passwords in this `.env` are new and random. Don't copy the one from your PC. For a fixed version put `FINEDGE_VERSION=sha-...` into `.env`.

### Step 5: open the bank on your PC

This is the only step that needs a program on your PC, because the tunnel starts there. Install two things once: the [AWS CLI](https://docs.aws.amazon.com/cli/latest/userguide/getting-started-install.html), 2.32 or newer, and the [Session Manager plugin](https://docs.aws.amazon.com/systems-manager/latest/userguide/session-manager-working-with-install-plugin.html). In PowerShell, with your server's id from the EC2 page:

```powershell
aws login --region ap-southeast-2     # opens the browser. Choose your project. No permanent key is stored
aws ssm start-session --region ap-southeast-2 --target i-0123456789abcdef0 --document-name AWS-StartPortForwardingSession --parameters "portNumber=5173,localPortNumber=15173"
```

Leave that window open and visit http://localhost:15173. Port 15173 does not disturb the FinEdge on your PC. For the test inbox, open a second tunnel with `portNumber=8025,localPortNumber=18025`.

### Step 6: an alarm by email (CloudWatch and SNS)

1. *CloudWatch*, *Alarms*, **Create alarm**, *Select metric*: *EC2*, *Per-Instance Metrics*, your server's `StatusCheckFailed`.
2. Statistic *Maximum*, period 5 minutes, *Greater/Equal* than `1`. Under *Additional configuration*: 2 out of 2 datapoints, and treat missing data as *good*, so a stopped server is no alarm.
3. Notification: *In alarm*, *Create new topic*, name `finedge-alarms`, your email address. That is SNS: a **topic** is the subject, a **subscription** is someone who hears about it.
4. Name: `finedge-server-ill`. Create it, then press the link in the email from AWS. Without that, no alarm reaches you.

It watches the computer, not the bank. If only the backend crashes, this alarm stays quiet.

### Step 7: backup, stop and start

A backup, in the server's terminal as `ubuntu`, in the folder `finedge`:

```sh
account=$(aws sts get-caller-identity --query Account --output text)
set -o pipefail      # an error in pg_dump must not look like a good backup
docker compose exec -T postgres sh -c 'pg_dump -U "$POSTGRES_USER" "$POSTGRES_DB"' | gzip \
  | aws s3 cp - "s3://finedge-backup-$account/db/$(date +%F-%H%M).sql.gz"
```

The file then appears in your bucket. A backup counts only after you have restored it once, into an empty database.

Stop and start: *EC2*, select the server, *Instance state*, *Stop* or *Start*. After a start, run the `docker compose ... up` line of step 4 again. The data is still there.

### Step 8: delete everything

**This also deletes the bank's data and the backups.** Do it before the free plan ends or when you are finished.

1. *EC2*: select the server, *Instance state*, **Terminate**. Its disk goes with it.
2. *EC2*, *Security Groups*: delete the one from step 3, once the server is gone.
3. *CloudWatch*: delete the alarm. *SNS*: delete the topic and the subscription.
4. *S3*: select the bucket, **Empty**, then **Delete**.
5. *IAM*, *Roles*: delete `finedge-server`.
6. Check that *EC2*, *Volumes* and *Elastic IPs* are empty. Look at *Billing* again the next day.

## 6. Making it public

The same server is now a public website. Only the way in changes:

```
Before: your PC ── tunnel ──────────────► website container
Now:    anyone ── https, port 443 ──► Caddy ──► website container ──► backend, database: still closed
```

| Part | Change |
|---|---|
| Address | An **Elastic IP**, an address that stays the same after a stop. It costs $0.005 per hour **also while the server is off**, $3.65 a month |
| Name | A domain, or a free subdomain from a service such as DuckDNS. A domain is a separate yearly bill |
| HTTPS | **Caddy**, a small web server installed on the server itself, in front of the website container. It gets a free Let's Encrypt certificate by itself and passes requests to the website |
| Firewall | Open ports **80 and 443 only**. Port 80 just sends people to HTTPS. Never 22, 5432, 8080 or 8025. You keep using Session Manager |
| Settings | `WEBSITE_URL=https://your-name`, `REFRESH_COOKIE_SECURE=true` |
| Switching off | Take away the 3-hour stop if it should always be reachable. Then your credits last under 4 months |

A load balancer would do the HTTPS part too, but costs $18.40 a month before traffic.

**What the application still needs.** The tunnel no longer protects it, and anyone can try it. The demo went live without these changes, so use invented data only:

- Spring Boot 3.5 gets no more free security updates, so move to a supported version.
- Limits per visitor on login, registration and the AI assistant. Otherwise someone guesses passwords or uses up your AI key.
- Different, strong passwords for every staff user.
- A clear notice on every page: a simulation, no real money, no real documents. Uploading real KYC papers must not happen.
- Decide about `OTP_SHOW_CODE`, `EMAIL_SHOW_CODE` and `DAY_END_SIMULATION`. They are handy in a demo and would be holes in a real bank.
- Backups every night by themselves, not by hand.

None of these changes is built yet.

## 7. How a real bank would do it

This is for interviews. We don't build it.

| Now | Later | Why | Sydney price per month |
|---|---|---|---|
| Tunnel | Application Load Balancer with HTTPS | Real users, several servers behind it | from $18.40, plus traffic |
| Compose on one server | EKS with our Helm chart, or ECS | A dead server is replaced by itself | $73.00 for the EKS control plane alone |
| PostgreSQL in a container | RDS PostgreSQL, Multi-AZ, with pgvector | Automatic backups and a standby in another zone | about $43 for the smallest with 20 GB |
| Kafka in a container | MSK, two small brokers | Copies of every event | about $84, plus disks |
| Redis in a container | ElastiCache | No care needed | from $17.52 |
| KYC files on disk | S3 | Several backends share them, and disks don't fill up | cents |
| `.env` | Secrets Manager | Access rules, history, rotation | $0.40 per secret |
| Tunnel for one person | Private subnets with NAT Gateway | Servers have no public address | $43.07 each, plus traffic |

Together that is well over $270 a month, which is why it stays a table.

**The code is ready for some of it.** The database address, Kafka and Redis come from environment variables, so RDS needs new settings and no new code. KYC files go through the interface `DocumentStorage`, so S3 needs one new class. That is the idea behind Laravel's `Storage` facade.

**SQS, SNS or Kafka?** SQS gives each message to one worker and then deletes it. SNS copies a message to many receivers. Kafka keeps events in order, and several consumer groups can read them, even again later. FinEdge has three groups, fraud, notifications and mails, reading the same events. On AWS, SNS in front of three SQS queues could do that too, without the replay and without a server to run.

**Deploying from GitHub.** A job after `publish` would ask AWS for temporary keys through **OIDC**: GitHub signs a note saying "this is a run on `main` of this repository", and an IAM role trusts exactly that note. No AWS key is stored in GitHub. Because our repository was created after 15 July 2026, the note [contains id numbers too](https://docs.github.com/en/actions/reference/security/oidc), `repo:OWNER@OWNER-ID/REPO@REPO-ID:ref:refs/heads/main`. Many older tutorials show the form without them, which would not match.

## 8. Laravel to AWS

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

## 9. Interview questions

**Have you deployed this to AWS?** "Yes, as a demo. It is one EC2 server with Docker Compose, an IAM role instead of stored keys, Session Manager for access, and Caddy for HTTPS. I back up the database to S3 by hand. The alarm is designed but not finished." Change the last sentence when it works.

**An IAM user or a role?** A user has long-lived credentials for a person. A role has no password. A person, server or pipeline takes it for a while and gets keys that expire. Programs should use roles.

**What is least privilege in your design?** The server may put and read objects under `db/` in one bucket, and use Session Manager. It cannot delete backups or touch anything else.

**Security group or network ACL?** A security group belongs to a server and is stateful: the answer to an allowed request gets through by itself. A network ACL belongs to a subnet and is stateless, so you need rules for both directions.

**How do you reach a server with no open port?** The agent on it calls out to Systems Manager. My session goes through that connection. IAM decides who may do it, and AWS records who started one.

**EBS or S3?** EBS is a disk for one server in one zone, good for a database. S3 stores whole objects over HTTP in several zones, good for backups and documents.

**Multi-AZ or a read replica?** Multi-AZ keeps a standby that takes over when the main database fails. A read replica answers extra read queries and may be slightly behind. For a ledger you read balances from the main database.

**Does RDS replace your backups?** It makes daily ones and can go back to a point in time. You still have to test restoring.

**How do you control cost?** One small server, no NAT Gateway, no load balancer, a fixed end date for the demo, and one documented step that deletes everything. A budget alert only warns.

**What fails first in your design?** The single server. Next would be moving the database to RDS, so that the servers hold no data and can be replaced.

## 10. What was tested and what was not

**Worked on real AWS on 30 and 31 December 2026:** the bucket, the role, the server, starting FinEdge with Docker Compose, the tunnel from the PC, the public address with HTTPS, and a first backup to S3.

**Tested without AWS**

- The [commands](AWS-COMMANDS.md), from the bucket to deleting everything, ran in order without an error for Sydney against [moto](https://github.com/getmoto/moto), a program that imitates AWS. The lookup of the Ubuntu image was left out. Moto accepts the commands but does not check permissions or start a real server.
- Creating `.env` with the Node.js container as user 1000.
- The backup command: a small PostgreSQL table was saved to the imitated S3 and restored into an empty database.

**Not tested**

- Restoring a backup from the real bucket.
- The alarm and its email.
- Whether 2 GB is enough over weeks or with many visitors.
- Deleting everything on real AWS (step 8).
