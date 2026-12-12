# Throwaway SSH host for exercising Tether Go end to end from an emulator.
# Local testing only. The login below (dev / tether-dev) is a fixed test
# fixture, not a secret: run the container published to loopback only
# (-p 127.0.0.1:2222:22) and never on a shared network.
FROM debian:bookworm-slim

RUN apt-get update \
 && apt-get install -y --no-install-recommends \
      openssh-server bash git tmux vim-tiny htop less procps ca-certificates locales \
 && rm -rf /var/lib/apt/lists/* \
 && sed -i 's/^# *en_US.UTF-8/en_US.UTF-8/' /etc/locale.gen && locale-gen \
 && mkdir -p /run/sshd

ENV LANG=en_US.UTF-8

RUN useradd -m -s /bin/bash dev \
 && echo 'dev:tether-dev' | chpasswd \
 && printf '%s\n' \
      'PasswordAuthentication yes' \
      'PubkeyAuthentication yes' \
      'PermitRootLogin no' \
      'ClientAliveInterval 30' \
      'PrintMotd no' \
      > /etc/ssh/sshd_config.d/tether-test.conf \
 && : > /etc/motd

# One stand-in script answers to every agent CLI name the app can launch.
COPY --chmod=755 fake-agent /usr/local/bin/fake-agent
RUN for tool in claude codex copilot opencode; do ln -s fake-agent /usr/local/bin/$tool; done
COPY --chmod=755 seed.sh /usr/local/share/tether-seed.sh
RUN su dev -c /usr/local/share/tether-seed.sh

EXPOSE 22
CMD ["/usr/sbin/sshd", "-D", "-e"]
