#include <cassert>
#include <queue>
#include <vector>

int main() {
    std::priority_queue<int, std::vector<int> > pq;
    pq.push(3);
    pq.push(1);
    assert(pq.top() == 3);
    return 0;
}
