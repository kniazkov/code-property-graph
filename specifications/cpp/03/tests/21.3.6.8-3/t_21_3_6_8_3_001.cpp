#include <cassert>
#include <string>

int main() {
    std::string a("abcdef");
    assert(a.compare(2, 2, std::string("cd")) == 0);
    return 0;
}
