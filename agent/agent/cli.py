from __future__ import annotations

import argparse
import asyncio
from pathlib import Path

from .client import DEFAULT_CONFIG_PATH, HostAgent, load_config, pair_with_relay


def main() -> None:
    parser = argparse.ArgumentParser(
        prog="remote-connect-agent",
        description="Remote Connect AI IDE Host Agent",
    )
    sub = parser.add_subparsers(dest="command", required=True)

    p_pair = sub.add_parser("pair", help="Pair this PC/Mac with an account on the Relay Server")
    p_pair.add_argument("--server", required=True, help="Relay URL, e.g. http://127.0.0.1:8787 or https://ag-relay.domain.com")
    p_pair.add_argument("--code", required=True, help="6-digit pairing code from the Android app")
    p_pair.add_argument("--name", default=None, help="Friendly display name for this PC")
    p_pair.add_argument("--mode", choices=("mock", "live"), default="mock", help="Antigravity adapter mode")
    p_pair.add_argument("--config", type=Path, default=DEFAULT_CONFIG_PATH)

    p_start = sub.add_parser("start", help="Start the outbound Host Agent")
    p_start.add_argument("--config", type=Path, default=DEFAULT_CONFIG_PATH)
    p_start.add_argument("--mode", choices=("mock", "live"), default=None, help="Override configured mode")
    p_start.add_argument("--heartbeat", type=float, default=60.0, help="Heartbeat interval in seconds")

    args = parser.parse_args()

    if args.command == "pair":
        cfg = asyncio.run(
            pair_with_relay(
                server_url=args.server,
                code=args.code,
                display_name=args.name,
                mode=args.mode,
                config_path=args.config,
            )
        )
        print(f"Paired successfully!")
        print(f"  Device ID : {cfg['deviceId']}")
        print(f"  Account   : {cfg['accountEmail']}")
        print(f"  Name      : {cfg['displayName']}")
        print(f"  Config    : {args.config}")
        return

    if args.command == "start":
        cfg = load_config(args.config)
        if args.mode:
            cfg["mode"] = args.mode
        agent = HostAgent(cfg, heartbeat_seconds=args.heartbeat)
        try:
            asyncio.run(agent.run_forever())
        except KeyboardInterrupt:
            print("\n[agent] Stopped.")


if __name__ == "__main__":
    main()
