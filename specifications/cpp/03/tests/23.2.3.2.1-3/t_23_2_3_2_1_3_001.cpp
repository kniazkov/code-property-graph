#include <cassert>
#include <queue>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(3);
    std::priority_queue<int> pq(v.begin(), v.end());
    assert(pq.top() == 3);
    return 0;
}
