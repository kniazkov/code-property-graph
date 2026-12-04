#include <cassert>
#include <limits>

char buffer[std::numeric_limits<unsigned char>::digits];

int main() {
    assert(sizeof(buffer) >= 1);
    return 0;
}
