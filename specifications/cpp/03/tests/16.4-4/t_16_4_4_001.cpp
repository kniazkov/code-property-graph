#include <cassert>
#include <cstring>

int main() {
#line 50 "renamed.cpp"
    assert(__LINE__ == 50 && std::strcmp(__FILE__, "renamed.cpp") == 0);
    return 0;
}
