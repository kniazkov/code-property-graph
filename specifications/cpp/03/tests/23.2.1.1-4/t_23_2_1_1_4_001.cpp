#include <cassert>
#include <deque>

int main() {
    std::deque<int> d(5, 1);
    assert(d.size() == 5);
    return 0;
}
