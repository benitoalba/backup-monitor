# The control node: the only computer that needs Ansible. It is a container because Ansible
# can't manage other computers from Windows.
FROM python:3.14.11-slim-trixie
RUN apt-get update \
    && apt-get install -y --no-install-recommends openssh-client \
    && rm -rf /var/lib/apt/lists/*
COPY requirements.txt /tmp/
RUN pip install --no-cache-dir --root-user-action=ignore -r /tmp/requirements.txt
COPY ssh_config /etc/ssh/ssh_config.d/10-test-servers.conf
RUN useradd --uid 1500 --create-home ansible \
    && install -d -o ansible -g ansible /public-key
USER ansible
# Ansible ignores an ansible.cfg that everyone can write, and files shared from Windows look
# like that. Naming the file here says that it can be trusted.
ENV ANSIBLE_CONFIG=/work/ansible/ansible.cfg
# A warning about one of Ansible's own libraries, repeated in every command
ENV PYTHONWARNINGS="ignore:DSA is deprecated"
WORKDIR /work/ansible
# Every new control node creates its own SSH key and shares only the public half.
CMD ["sh", "-c", "[ -f ~/.ssh/id_ed25519 ] || ssh-keygen -q -t ed25519 -N '' -f ~/.ssh/id_ed25519; cp ~/.ssh/id_ed25519.pub /public-key/ansible && exec sleep infinity"]
