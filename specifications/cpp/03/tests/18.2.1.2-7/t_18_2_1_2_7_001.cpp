#include <cassert>
#include <limits>
#include <climits>

int main() {
    assert(std::numeric_limits<int>::digits ==
           static_cast<int>(sizeof(int) * CHAR_BIT - 1));
    return 0;
}
