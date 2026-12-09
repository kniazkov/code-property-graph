#include <cstring>
#include <sstream>

int main() {
    std::istringstream is("hello world");
    char buf[16];
    is >> buf;
    return (std::strcmp(buf, "hello") == 0) ? 0 : 1;
}
