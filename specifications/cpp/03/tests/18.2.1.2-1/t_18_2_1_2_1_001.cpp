#include <cassert>
#include <limits>
#include <climits>

int main() {
    assert(std::numeric_limits<int>::min() == INT_MIN);
    return 0;
}
