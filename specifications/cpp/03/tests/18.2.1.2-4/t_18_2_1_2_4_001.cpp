#include <cassert>
#include <limits>
#include <climits>

int main() {
    assert(std::numeric_limits<int>::max() == INT_MAX);
    return 0;
}
