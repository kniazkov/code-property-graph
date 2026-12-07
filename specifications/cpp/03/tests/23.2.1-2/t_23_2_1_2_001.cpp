#include <cassert>
#include <deque>

int main() {
    std::deque<int> d;
    d.push_back(1);
    d.push_back(2);
    d.push_front(0);
    assert(d.size() == 3);
    assert(d.front() == 0);
    assert(d.back() == 2);
    return 0;
}
