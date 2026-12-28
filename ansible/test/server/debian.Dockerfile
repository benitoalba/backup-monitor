# A test server with Debian or Ubuntu: systemd, SSH and a user for Ansible, like a new server.
# curl is missing on purpose, because installing what the backup needs is the work of the role.
ARG IMAGE=debian:13.8
FROM ${IMAGE}
RUN apt-get update \
    && apt-get install -y --no-install-recommends dbus openssh-server python3 sudo systemd systemd-sysv \
    && rm -rf /var/lib/apt/lists/* /etc/ssh/ssh_host_*
# The number is the same in the control node, or SSH would not trust the file with its key.
RUN useradd --uid 1500 --create-home --shell /bin/bash ansible \
    && echo 'ansible ALL=(ALL) NOPASSWD: ALL' > /etc/sudoers.d/ansible \
    && chmod 0440 /etc/sudoers.d/ansible
COPY sshd.conf /etc/ssh/sshd_config.d/10-ansible.conf
COPY ssh-host-keys.service /etc/systemd/system/
RUN systemctl enable ssh-host-keys.service ssh.service
STOPSIGNAL SIGRTMIN+3
CMD ["/sbin/init"]
