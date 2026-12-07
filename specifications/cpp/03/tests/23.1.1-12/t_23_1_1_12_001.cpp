#include <cassert>
#include <deque>

int main() {
    std::deque<int> d;
    d.push_front(1);
    d.push_back(2);
    assert(d.front() == 1);
    assert(d.back() == 2);
    d.pop_front();
    d.pop_back();
    assert(d.empty());
    return 0;
}
