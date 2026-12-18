# 重复与异常调用

首次失败也入账。第一次调用和重复调用均列出，重复部分是相对单次执行的增量，不能直接认定为可节省金额。

## INVALID_JSON_RETRY [f30068da4](http://localhost:13000/project/agent-w1/traces/f30068da4b71a6121e41f97f54558a59)

completed,high_cost,retry

- retrieval.search ae02427b0e54ce27 首次 160 µs，无模型调用，指纹 41255a57cf3a9ea280945f980c8319c9fa0b69489510eee63399f85ed20ddf00

- llm.chat 66e53c09611e084e 首次 4 µs，输入 24 输出 2，USD 3e-05，指纹 adb5ef66f0f4750f3cd2bb4cfc0ed4715581cf9edb0302b35503c60a6c033fe0

- llm.chat de0affb24ec9537f 增量 3 µs，输入 28 输出 8，USD 5.2e-05，指纹 adb5ef66f0f4750f3cd2bb4cfc0ed4715581cf9edb0302b35503c60a6c033fe0

## REPEAT_SEARCH [ecfc92d29](http://localhost:13000/project/agent-w1/traces/ecfc92d29c433591e5fd3d2f00ec49a2)

completed,repeat_search

- retrieval.search 8283f89d5b4bc78c 首次 193 µs，无模型调用，指纹 1ec5005d6f00a6ac899877fc279f9fa7c310227b89521aaef7f01226aaf8ede1

- retrieval.search 7aeb462c7dcf8cb8 增量 75 µs，无模型调用，指纹 1ec5005d6f00a6ac899877fc279f9fa7c310227b89521aaef7f01226aaf8ede1

- llm.chat 6593413ba859abd0 首次 4 µs，输入 24 输出 5，USD 3.9e-05，指纹 20bcde1abf943588f2eb03fef5a54bdece32428ea55ad0b95055c836dd673048

## MODEL_TIMEOUT [48575699e](http://localhost:13000/project/agent-w1/traces/48575699ec156752e116a6e31b487056)

timeout,unknown_cost

- retrieval.search 0b7397b0352afa34 首次 203 µs，无模型调用，指纹 78479358ae6752ec1ad610fad743f66ee9b4cef770939d3fef95a9daa1239074

- llm.chat aec5e010fae35057 首次 39 µs，用量与成本未知，指纹 d813d88a5c03c711781d56435797d27e3ebbcb744244a1cf38dd149ceaf60f18

## SLOW [c3afe6ad4](http://localhost:13000/project/agent-w1/traces/c3afe6ad4342c63cce9daab368880ea8)

completed,slow_low_tokens

- retrieval.search dff92e7cb2357ccb 首次 166 µs，无模型调用，指纹 77552351227301f2d136dce6cc1609e64291715ec90cf8442586fe0c32fbcb0b

- llm.chat 818dd78fc1505059 首次 130696 µs，输入 24 输出 5，USD 3.9e-05，指纹 6342889be691925fa7cbd6e4278712b8ae96205e60743cfcaf95f031f196d9c9
