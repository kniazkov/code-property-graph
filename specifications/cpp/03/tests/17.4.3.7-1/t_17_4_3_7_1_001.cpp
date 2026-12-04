#include <cassert>
#include <cstring>

int main() {
    char a[4] = { 'a', 'b', 'c', '\0' };
    char* p = a;
    assert(std::strlen(p) == 3);
    return 0;
}
