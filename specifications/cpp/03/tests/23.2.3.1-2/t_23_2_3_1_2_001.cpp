#include <cassert>
#include <queue>

int main() {
    std::queue<int> x;
    x.push(1);
    std::queue<int> y;
    y.push(1);
    assert(x == y);
    return 0;
}
