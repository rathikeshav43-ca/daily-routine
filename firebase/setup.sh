#!/usr/bin/env bash
# One-time setup for the Life Manager emergency vault. Run it in Google Cloud Shell, signed in as the project owner:
#
#   bash <(curl -sL https://raw.githubusercontent.com/rathikeshav43-ca/daily-routine/main/firebase/setup.sh)
#
# What it does (safe to run again; each step is skipped if already done):
#   1. switches on the Google APIs the vault uses
#   2. creates the Firestore database (Mumbai), the Storage bucket and email/password sign-in, if missing
#   3. creates a deploy account "github-deploy" with only the roles a deploy needs (not Owner)
#   4. lets GitHub Actions use that account through Workload Identity Federation: short-lived tokens,
#      only for rathikeshav43-ca/daily-routine on the main branch. No key file is ever created.
#   5. asks for the Gmail address and App Password (typing is hidden) and stores them in Secret Manager.
#      They never go to GitHub, the repo, or anyone else.
set -uo pipefail

P="life-manager-75ef1"
REPO="rathikeshav43-ca/daily-routine"
REGION="asia-south1"
POOL="github"
PROVIDER="daily-routine"
SA_NAME="github-deploy"
SA="$SA_NAME@$P.iam.gserviceaccount.com"

ok()   { printf '  \033[32m✓\033[0m %s\n' "$*"; }
warn() { printf '  \033[33m!\033[0m %s\n' "$*"; TODO+=("$*"); }
step() { printf '\n\033[1m%s\033[0m\n' "$*"; }
TODO=()

gcloud config set project "$P" >/dev/null 2>&1
N=$(gcloud projects describe "$P" --format='value(projectNumber)' 2>/dev/null)
if [ -z "$N" ]; then echo "Can't see project $P. Open Cloud Shell from the console with that project selected."; exit 1; fi
TOKEN() { gcloud auth print-access-token; }
api() { curl -s -H "Authorization: Bearer $(TOKEN)" -H "x-goog-user-project: $P" -H "Content-Type: application/json" "$@"; }

step "1/5  Switching on the APIs (takes a minute or two)"
gcloud services enable \
  iam.googleapis.com iamcredentials.googleapis.com sts.googleapis.com cloudresourcemanager.googleapis.com \
  compute.googleapis.com cloudfunctions.googleapis.com run.googleapis.com cloudbuild.googleapis.com \
  artifactregistry.googleapis.com cloudscheduler.googleapis.com secretmanager.googleapis.com pubsub.googleapis.com \
  eventarc.googleapis.com firestore.googleapis.com firebasestorage.googleapis.com storage.googleapis.com \
  identitytoolkit.googleapis.com firebasehosting.googleapis.com firebaserules.googleapis.com firebase.googleapis.com \
  cloudbilling.googleapis.com runtimeconfig.googleapis.com logging.googleapis.com \
  && ok "APIs on" || warn "Some APIs didn't switch on; run the script again in a minute."

step "2/5  Database, storage and sign-in"
if gcloud firestore databases describe --database='(default)' >/dev/null 2>&1; then ok "Firestore database exists"
elif gcloud firestore databases create --location="$REGION" --type=firestore-native >/dev/null 2>&1; then ok "Firestore database created in Mumbai"
else warn "Create the Firestore database: Firebase console › Firestore Database › Create (asia-south1, production mode)"; fi

if api "https://firebasestorage.googleapis.com/v1beta/projects/$P/buckets" | grep -q '"name"'; then ok "Storage bucket exists"
else
  r=$(api -X POST "https://firebasestorage.googleapis.com/v1alpha/projects/$P/defaultBucket" -d "{\"location\":\"$REGION\"}")
  if echo "$r" | grep -q '"name"'; then ok "Storage bucket created"
  else warn "Set up Storage: Firebase console › Storage › Get started (production mode)"; fi
fi

r=$(api -X PATCH "https://identitytoolkit.googleapis.com/admin/v2/projects/$P/config?updateMask=signIn.email.enabled,signIn.email.passwordRequired" \
      -d '{"signIn":{"email":{"enabled":true,"passwordRequired":true}}}')
if echo "$r" | grep -q '"enabled": *true'; then ok "Email/password sign-in on"
else warn "Turn on sign-in: Firebase console › Authentication › Get started › Email/Password › Enable"; fi

step "3/5  Deploy account (least privilege, no key)"
gcloud iam service-accounts describe "$SA" >/dev/null 2>&1 \
  || gcloud iam service-accounts create "$SA_NAME" --display-name="GitHub deploy (Life Manager vault)" >/dev/null
for role in firebase.admin cloudfunctions.admin run.admin iam.serviceAccountUser cloudscheduler.admin \
            secretmanager.admin artifactregistry.admin cloudbuild.builds.editor serviceusage.serviceUsageConsumer \
            datastore.owner storage.admin pubsub.admin; do
  gcloud projects add-iam-policy-binding "$P" --member="serviceAccount:$SA" --role="roles/$role" --condition=None -q >/dev/null 2>&1 \
    || warn "Couldn't give roles/$role to $SA"
done
ok "github-deploy ready"
# Cloud Build runs as the default compute account; make sure it can build functions (harmless if already allowed)
CSA="$N-compute@developer.gserviceaccount.com"
for role in cloudbuild.builds.builder artifactregistry.writer logging.logWriter storage.objectViewer; do
  gcloud projects add-iam-policy-binding "$P" --member="serviceAccount:$CSA" --role="roles/$role" --condition=None -q >/dev/null 2>&1 || true
done

step "4/5  GitHub ↔ Google trust (Workload Identity Federation)"
gcloud iam workload-identity-pools describe "$POOL" --location=global >/dev/null 2>&1 \
  || gcloud iam workload-identity-pools create "$POOL" --location=global --display-name="GitHub Actions" >/dev/null
gcloud iam workload-identity-pools providers describe "$PROVIDER" --location=global --workload-identity-pool="$POOL" >/dev/null 2>&1 \
  || gcloud iam workload-identity-pools providers create-oidc "$PROVIDER" --location=global --workload-identity-pool="$POOL" \
       --display-name="daily-routine (main)" --issuer-uri="https://token.actions.githubusercontent.com" \
       --attribute-mapping="google.subject=assertion.sub,attribute.repository=assertion.repository,attribute.ref=assertion.ref" \
       --attribute-condition="assertion.repository=='$REPO' && assertion.ref=='refs/heads/main'" >/dev/null
gcloud iam service-accounts add-iam-policy-binding "$SA" --role="roles/iam.workloadIdentityUser" \
  --member="principalSet://iam.googleapis.com/projects/$N/locations/global/workloadIdentityPools/$POOL/attribute.repository/$REPO" -q >/dev/null \
  && ok "Only $REPO (main branch) can deploy, with tokens that expire within the hour"

step "5/5  Gmail for the vault's emails (typing is hidden)"
put_secret() { # name value
  if gcloud secrets describe "$1" >/dev/null 2>&1; then printf '%s' "$2" | gcloud secrets versions add "$1" --data-file=- >/dev/null
  else printf '%s' "$2" | gcloud secrets create "$1" --replication-policy=automatic --data-file=- >/dev/null; fi
}
ask=y
if gcloud secrets describe GMAIL_APP_PASSWORD >/dev/null 2>&1; then
  read -r -p "  Gmail is already saved. Replace it? [y/N] " ask < /dev/tty; ask=${ask:-n}
fi
if [[ "$ask" =~ ^[Yy] ]]; then
  read -r -p "  Gmail address the vault sends from: " GU < /dev/tty
  read -r -s -p "  Its 16-letter App Password (hidden): " GP < /dev/tty; echo
  GP=$(printf '%s' "$GP" | tr -d '[:space:]')
  if [[ ! "$GU" =~ ^[^@[:space:]]+@[^@[:space:]]+$ ]]; then warn "That email doesn't look right; run the script again."
  elif [ ${#GP} -ne 16 ]; then warn "An App Password has 16 letters; run the script again."
  else put_secret GMAIL_USER "$GU" && put_secret GMAIL_APP_PASSWORD "$GP" && ok "Saved in Secret Manager"; fi
  unset GP
else ok "Keeping the saved Gmail"; fi

step "Done"
if [ ${#TODO[@]} -eq 0 ]; then echo "  Everything is set. Tell Claude it's done."
else echo "  Almost: please do these, then tell Claude:"; for t in "${TODO[@]}"; do echo "   • $t"; done; fi
