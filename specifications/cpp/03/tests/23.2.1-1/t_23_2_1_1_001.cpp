#include <cassert>
#include <deque>

int main() {
    std::deque<int> d;
    d.push_front(1);
    d.push_back(2);
    assert(d[0] == 1);
    assert(d[1] == 2);
    return 0;
}
