#include <cassert>
#include <queue>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(2);
    v.push_back(4);
    std::priority_queue<int> pq(v.begin(), v.end());
    assert(pq.size() == 2);
    assert(pq.top() == 4);
    return 0;
}
