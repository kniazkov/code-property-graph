#include <cassert>
#include <string>

int main() {
    std::string s("baaa");
    assert(s.find_last_not_of(std::string("a")) == 0);
    return 0;
}
