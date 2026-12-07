#include <cassert>
#include <deque>

int main() {
    std::deque<int> d;
    d.push_front(1);
    d.push_back(2);
    assert(d.front() == 1);
    assert(d.back() == 2);
    return 0;
}
