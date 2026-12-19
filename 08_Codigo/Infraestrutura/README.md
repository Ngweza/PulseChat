# Infraestrutura PulseChat

A configuração da infraestrutura está integrada na pasta Backend para preservar os caminhos do Docker Compose e dos scripts de instalação.

## Componentes

- PostgreSQL 17.12
- Patroni
- etcd
- HAProxy
- Redis
- Nginx
- Docker Compose

## Ficheiros

- ../Backend/ha/
- ../Backend/docker-compose.ha.yml
- ../Backend/nginx.conf
- ../Backend/database/

## Instalação automática

Após importar a imagem Spilo necessária, executar:

cd ../Backend
sh ha/install.sh

A imagem Spilo ARM64 é distribuída separadamente.
