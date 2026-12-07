#include <cassert>
#include <deque>

int main() {
    std::deque<int> x(1, 1);
    std::deque<int> y(1, 2);
    swap(x, y);
    assert(x[0] == 2);
    assert(y[0] == 1);
    return 0;
}
