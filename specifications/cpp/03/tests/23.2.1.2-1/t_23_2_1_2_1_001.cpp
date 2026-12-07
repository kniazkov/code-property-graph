#include <cassert>
#include <deque>

int main() {
    std::deque<int> d(2, 1);
    d.resize(4, 9);
    assert(d.size() == 4);
    assert(d[2] == 9 && d[3] == 9);
    d.resize(1);
    assert(d.size() == 1);
    return 0;
}
