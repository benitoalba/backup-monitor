# A test server of the Red Hat family. debian.Dockerfile explains the details.
FROM almalinux:10.3
RUN dnf install -y openssh-server python3 sudo systemd \
    && dnf clean all \
    && rm -f /etc/ssh/ssh_host_*
RUN useradd --uid 1500 --create-home ansible \
    && echo 'ansible ALL=(ALL) NOPASSWD: ALL' > /etc/sudoers.d/ansible \
    && chmod 0440 /etc/sudoers.d/ansible
COPY sshd.conf /etc/ssh/sshd_config.d/10-ansible.conf
COPY ssh-host-keys.service /etc/systemd/system/
RUN systemctl enable ssh-host-keys.service sshd.service
STOPSIGNAL SIGRTMIN+3
CMD ["/sbin/init"]
