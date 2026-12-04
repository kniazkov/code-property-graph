#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<int>::is_exact);
    return 0;
}
