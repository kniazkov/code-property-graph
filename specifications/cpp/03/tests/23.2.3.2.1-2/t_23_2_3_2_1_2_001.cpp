#include <cassert>
#include <queue>

int main() {
    std::priority_queue<int> pq;
    pq.push(2);
    pq.push(5);
    pq.push(1);
    assert(pq.top() == 5);
    return 0;
}
