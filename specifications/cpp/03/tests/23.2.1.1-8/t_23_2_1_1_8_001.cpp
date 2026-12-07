#include <cassert>
#include <deque>

int main() {
    std::deque<int> d;
    d.push_back(1);
    d.assign(3, 5);
    assert(d.size() == 3);
    assert(d[0] == 5 && d[2] == 5);
    return 0;
}
