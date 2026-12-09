#include <cstring>
#include <sstream>

int main() {
    std::istringstream is("abcdef");
    char buf[16];
    is.width(3);
    is >> buf;
    return (std::strcmp(buf, "ab") == 0 && is.width() == 0) ? 0 : 1;
}
