# A test server of the Red Hat family. debian.Dockerfile explains the details. AlmaLinux already has
# a service that creates the SSH keys of the server.
FROM almalinux:10.3
RUN dnf install -y openssh-server python3 sudo systemd \
    && dnf clean all
RUN useradd --uid 1500 --create-home ansible \
    && echo 'ansible ALL=(ALL) NOPASSWD: ALL' > /etc/sudoers.d/ansible \
    && chmod 0440 /etc/sudoers.d/ansible
# Here nobody has permission to read this file, and root reads it with a special one. On a computer with
# Ubuntu, AppArmor takes that one away, also inside a container, and then nobody can sign in.
RUN chmod 0400 /etc/shadow
COPY sshd.conf /etc/ssh/sshd_config.d/10-ansible.conf
RUN systemctl enable sshd.service
STOPSIGNAL SIGRTMIN+3
CMD ["/sbin/init"]
