#include <cassert>

int main() {
    unsigned char zero = 0;
    int complement = ~zero;
    assert(complement == -1);
    return 0;
}
