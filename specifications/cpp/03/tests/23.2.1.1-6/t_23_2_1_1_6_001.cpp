#include <cassert>
#include <deque>
#include <vector>

int main() {
    std::vector<int> src(4, 9);
    std::deque<int> d(src.begin(), src.end());
    assert(d.size() == 4);
    return 0;
}
