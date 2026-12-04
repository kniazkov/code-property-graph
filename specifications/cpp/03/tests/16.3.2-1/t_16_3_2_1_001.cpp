#include <cassert>
#include <cstring>

#define STR(x) #x

int main() {
    assert(std::strcmp(STR(abc), "abc") == 0);
    return 0;
}
