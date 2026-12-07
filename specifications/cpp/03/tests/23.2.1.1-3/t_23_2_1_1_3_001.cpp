#include <cassert>
#include <deque>

int main() {
    std::deque<int> d(3, 7);
    assert(d.size() == 3);
    assert(d[0] == 7 && d[2] == 7);
    return 0;
}
