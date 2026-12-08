#!/usr/bin/env bash
set -euo pipefail
umask 077
cd -- "$(dirname -- "${BASH_SOURCE[0]}")"

usage() {
  echo "用法：./deploy.sh [up|init|status|logs [db|backend|web]|backup|stop]"
  echo "无参数：构建并启动。init：仅生成配置。stop：停止服务，保留数据。"
}
die() { echo "错误：$*" >&2; exit 1; }

action=${1:-up}
case "$action" in
  -h|--help|help) usage; exit 0 ;;
  logs) [[ $# -le 2 && ${2:-db} =~ ^(db|backend|web)$ ]] || { usage >&2; exit 2; } ;;
  up|init|status|backup|stop) [[ $# -le 1 ]] || { usage >&2; exit 2; } ;;
  *) usage >&2; exit 2 ;;
esac

project=${APPROVAL_PROJECT:-approval-system}
[[ $project =~ ^[a-z0-9][a-z0-9_-]*$ ]] || die "APPROVAL_PROJECT 必须是有效的 Compose 项目名"
state=.approval
envfile=$state/deploy.env
compose=(docker compose -p "$project" -f compose.yaml --env-file "$envfile")
command -v docker >/dev/null && docker compose version >/dev/null || die "请先安装 Docker Engine 和 Compose 插件"
docker info >/dev/null || die "无法访问 Docker，请检查服务状态和当前用户权限"

if [[ ! -f $envfile ]]; then
  [[ $action == up || $action == init ]] || die "缺少 ${envfile}，请检查部署目录"
  volumes=$(docker volume ls -q --filter "label=com.docker.compose.project=$project")
  [[ -z $volumes ]] || die "检测到已有部署卷；请从备份恢复原 ${envfile}，不要生成新密钥"
  command -v openssl >/dev/null || die "首次部署需安装 openssl 以生成随机密钥"
  mkdir -p "$state"
  tmp=$(mktemp "$state/.init.XXXXXX")
  trap 'rm -f -- "$tmp"' EXIT
  for key in APPROVAL_DB_ROOT_PASSWORD APPROVAL_DB_PASSWORD APPROVAL_JWT_SECRET; do
    value=$(openssl rand -hex 32)
    printf '%s=%s\n' "$key" "$value" >>"$tmp"
  done
  printf 'APPROVAL_BIND=127.0.0.1\nAPPROVAL_PORT=8080\n' >>"$tmp"
  ln "$tmp" "$envfile" || die "另一个进程正在初始化，请稍后重试"
  rm -f -- "$tmp"
  trap - EXIT
  echo "已生成 ${envfile}，请与数据备份一起妥善保存。"
fi
if [[ $action == up || $action == init ]]; then
  touch "$state/backend.env"
fi
# Credentials must always come from the saved file, not a stale operator shell.
unset APPROVAL_DB_ROOT_PASSWORD APPROVAL_DB_PASSWORD APPROVAL_JWT_SECRET
"${compose[@]}" config -q

case "$action" in
  init) echo "配置就绪。可编辑 $envfile 和 $state/backend.env，然后执行 ./deploy.sh" ;;
  up)
    [[ -r database.sql ]] || die "缺少 database.sql，请使用完整项目目录"
    help=$(docker compose up --help)
    [[ $help == *--wait-timeout* ]] || die "请升级 Docker Compose 插件（需要 up --wait-timeout）"
    "${compose[@]}" build
    if ! "${compose[@]}" up -d --no-build --wait --wait-timeout 240; then
      "${compose[@]}" ps -a >&2
      die "服务未就绪；请用 ./deploy.sh logs 检查。已有库请核对 README 的迁移步骤。"
    fi
    addr=$("${compose[@]}" port web 80)
    echo "部署就绪：http://${addr/#0.0.0.0/127.0.0.1} （服务器本机）"
    ;;
  status) "${compose[@]}" ps -a ;;
  logs) shift; "${compose[@]}" logs --tail=100 -f "$@" ;;
  stop) "${compose[@]}" stop ;;
  backup)
    mkdir -p "$state/backups"
    tmp=$(mktemp "$state/backups/.dump.XXXXXX")
    trap 'rm -f -- "$tmp"' EXIT
    "${compose[@]}" exec -T db sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" exec mysqldump -u"$MYSQL_USER" --single-transaction --no-tablespaces --set-gtid-purged=OFF "$MYSQL_DATABASE"' | gzip > "$tmp"
    dest="$state/backups/approval-$(date -u +%Y%m%dT%H%M%SZ)-$$.sql.gz"
    mv -- "$tmp" "$dest"
    echo "数据库备份：$dest"
    ;;
esac
