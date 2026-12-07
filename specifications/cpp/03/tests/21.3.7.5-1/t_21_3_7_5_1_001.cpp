#include <cassert>
#include <string>

int main() {
    assert(std::string("ac") > std::string("ab"));
    return 0;
}
