#include <cassert>
#include <functional>
#include <queue>

int main() {
    std::priority_queue<int, std::vector<int>, std::less<int> > pq;
    pq.push(1);
    assert(pq.top() == 1);
    return 0;
}
