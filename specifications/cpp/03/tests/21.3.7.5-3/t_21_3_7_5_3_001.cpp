#include <cassert>
#include <string>

int main() {
    assert(std::string("ac") > "ab");
    return 0;
}
