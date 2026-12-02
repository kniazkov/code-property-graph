#include <cassert>

int main() {
    assert(sizeof(signed char) <= sizeof(short int));
    assert(sizeof(short int) <= sizeof(int));
    assert(sizeof(int) <= sizeof(long int));
    return 0;
}
