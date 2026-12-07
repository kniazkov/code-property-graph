#include <cassert>
#include <queue>

int main() {
    std::priority_queue<int> pq;
    pq.push(1);
    pq.push(3);
    pq.pop();
    assert(pq.top() == 1);
    return 0;
}
