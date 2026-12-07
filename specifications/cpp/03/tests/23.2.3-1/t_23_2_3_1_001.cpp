#include <cassert>
#include <deque>
#include <queue>

int main() {
    std::deque<int> d;
    d.push_back(1);
    std::queue<int> q(d);
    assert(q.size() == 1);
    return 0;
}
