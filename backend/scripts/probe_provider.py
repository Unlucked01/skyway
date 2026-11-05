import argparse
import json
import os
from skyway.probe import probe

if __name__ == "__main__":
    p=argparse.ArgumentParser()
    p.add_argument("origin"); p.add_argument("destination"); p.add_argument("date")
    a=p.parse_args()
    try:
        result=probe(a.origin,a.destination,a.date,os.getenv("SERPAPI_API_KEY", ""))
        print(json.dumps(result,ensure_ascii=False,indent=2))
    except ValueError as e:
        p.exit(1, str(e)+"\n")
