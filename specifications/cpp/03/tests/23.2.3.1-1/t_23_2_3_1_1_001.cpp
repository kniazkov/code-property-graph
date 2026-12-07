#include <cassert>
#include <list>
#include <queue>

int main() {
    std::queue<int, std::list<int> > q;
    q.push(1);
    q.push(2);
    assert(q.front() == 1);
    assert(q.back() == 2);
    return 0;
}
