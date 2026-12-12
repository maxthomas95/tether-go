#!/bin/bash
# Seed a home directory that looks like a machine agent CLIs have been used on:
# a few git repos in different states and transcripts in each CLI's own layout.
set -e
cd "$HOME"
git config --global user.name "Dev"
git config --global user.email "dev@example.test"
git config --global init.defaultBranch main

mk_repo() {
  mkdir -p "$1" && cd "$1" && git init -q
  echo "# $(basename "$1")" > README.md && git add . && git commit -q -m "init"
  cd "$HOME"
}
mk_repo projects/demo-api
mk_repo projects/web-app
mk_repo projects/infra
( cd projects/web-app && git checkout -q -b feat/checkout && echo "wip" > cart.ts && echo "more" >> README.md )
( cd projects/infra && echo "x" > untracked.tf )
mkdir -p projects/scratch notes

uuid() { cat /proc/sys/kernel/random/uuid; }
ts() { date -u -d "$1" +%Y-%m-%dT%H:%M:%S.000Z; }

claude_chat() { # dir, age, first prompt, last prompt, title kind, title, model, in, out
  local dir="$1" id; id="$(uuid)"
  local project; project="$(echo "$HOME/$dir" | sed 's/[^A-Za-z0-9]/-/g')"
  local f="$HOME/.claude/projects/$project/$id.jsonl"
  mkdir -p "$(dirname "$f")"
  {
    printf '{"type":"user","sessionId":"%s","cwd":"%s","timestamp":"%s","message":{"role":"user","content":"%s"}}\n' "$id" "$HOME/$dir" "$(ts "$2")" "$3"
    printf '{"type":"assistant","sessionId":"%s","timestamp":"%s","message":{"role":"assistant","model":"%s","content":[{"type":"text","text":"On it."}],"usage":{"input_tokens":%s,"output_tokens":%s,"cache_creation_input_tokens":1200,"cache_read_input_tokens":48000}}}\n' "$id" "$(ts "$2")" "$7" "$8" "$9"
    [ "$5" = "ai" ]     && printf '{"type":"ai-title","sessionId":"%s","aiTitle":"%s"}\n' "$id" "$6"
    [ "$5" = "custom" ] && printf '{"type":"custom-title","sessionId":"%s","customTitle":"%s"}\n' "$id" "$6"
    printf '{"type":"user","sessionId":"%s","cwd":"%s","timestamp":"%s","message":{"role":"user","content":"%s"}}\n' "$id" "$HOME/$dir" "$(ts "$2")" "$4"
    printf '{"type":"assistant","sessionId":"%s","timestamp":"%s","message":{"role":"assistant","model":"%s","content":[{"type":"text","text":"Done."}],"usage":{"input_tokens":%s,"output_tokens":%s,"cache_creation_input_tokens":0,"cache_read_input_tokens":52000}}}\n' "$id" "$(ts "$2")" "$7" "$8" "$9"
  } > "$f"
  touch -d "$2" "$f"
}
claude_chat projects/demo-api "10 minutes ago" "Add pagination to the orders endpoint" "now add tests for the cursor edge cases" ai "Paginate the orders endpoint" claude-opus-5-5 4200 1800
claude_chat projects/demo-api "3 hours ago"   "Why is the auth middleware slow?" "ok ship it" custom "Auth middleware perf" claude-sonnet-5-5 9100 2400
claude_chat projects/demo-api "2 days ago"    "Bump dependencies and fix what breaks" "thanks" none "" claude-sonnet-5-5 3000 900
claude_chat projects/web-app  "40 minutes ago" "Build the checkout flow from the Figma notes" "the totals are off by tax, fix" ai "Checkout flow" claude-opus-5-5 15200 6100
claude_chat projects/web-app  "6 days ago"    "Set up Playwright" "run them again" ai "Playwright setup" claude-haiku-5-5 2100 700
claude_chat projects/infra    "1 day ago"     "Draft a Terraform module for the queue" "add outputs" ai "Queue Terraform module" claude-sonnet-5-5 5200 2000

codex_chat() { # dir, age, prompt
  local id; id="$(uuid)"
  local day; day="$(date -u -d "$2" +%Y/%m/%d)"
  local stamp; stamp="$(date -u -d "$2" +%Y-%m-%dT%H-%M-%S)"
  local f="$HOME/.codex/sessions/$day/rollout-$stamp-$id.jsonl"
  mkdir -p "$(dirname "$f")"
  {
    printf '{"timestamp":"%s","type":"session_meta","payload":{"id":"%s","timestamp":"%s","cwd":"%s","originator":"codex_cli_rs","source":"cli"}}\n' "$(ts "$2")" "$id" "$(ts "$2")" "$HOME/$1"
    printf '{"timestamp":"%s","type":"turn_context","payload":{"cwd":"%s","model":"gpt-5.5-codex","effort":"high"}}\n' "$(ts "$2")" "$HOME/$1"
    printf '{"timestamp":"%s","type":"event_msg","payload":{"type":"token_count","info":{"total_token_usage":{"input_tokens":21000,"cached_input_tokens":15000,"output_tokens":3200,"reasoning_output_tokens":900,"total_tokens":24200},"last_token_usage":{"input_tokens":7000,"cached_input_tokens":5000,"output_tokens":1100,"reasoning_output_tokens":300,"total_tokens":8100},"model_context_window":272000}}}\n' "$(ts "$2")"
  } > "$f"
  touch -d "$2" "$f"
  printf '{"session_id":"%s","ts":%s,"text":"%s"}\n' "$id" "$(date -u -d "$2" +%s)" "$3" >> "$HOME/.codex/history.jsonl"
}
codex_chat projects/demo-api "25 minutes ago" "Refactor the rate limiter into its own module"
codex_chat projects/web-app  "5 hours ago"    "Find the flaky test in the cart suite"
codex_chat projects/scratch  "4 days ago"     "Write a script to dedupe these CSVs"

copilot_chat() { # dir, age, summary
  local id; id="$(uuid)"
  local d="$HOME/.copilot/session-state/$id"
  mkdir -p "$d"
  printf 'id: %s\ncwd: %s\nsummary: %s\nrepository: example/%s\nbranch: main\n' "$id" "$HOME/$1" "$3" "$(basename "$1")" > "$d/workspace.yaml"
  printf '{"type":"user.message","timestamp":"%s","data":{"content":"%s"}}\n' "$(ts "$2")" "$3" > "$d/events.jsonl"
  touch -d "$2" "$d/events.jsonl" "$d/workspace.yaml"
}
copilot_chat projects/infra "2 hours ago" "Explain the state locking setup"
