#include <cassert>
#include <cstring>

#define S(x) #x

int main() {
    assert(std::strcmp(S(a   b), "a b") == 0);
    return 0;
}
