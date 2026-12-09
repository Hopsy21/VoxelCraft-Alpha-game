# VoxelSoftworks Relay as a container (Railway, Fly.io, any Docker host).
FROM python:3.12-alpine
WORKDIR /app
COPY vx_relay.py .
ENV PORT=25570
EXPOSE 25570
CMD ["sh", "-c", "python3 -u vx_relay.py --port ${PORT}"]
