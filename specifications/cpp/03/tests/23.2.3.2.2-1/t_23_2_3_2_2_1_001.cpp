#include <cassert>
#include <queue>

int main() {
    std::priority_queue<int> pq;
    pq.push(1);
    pq.push(3);
    assert(pq.top() == 3);
    return 0;
}
