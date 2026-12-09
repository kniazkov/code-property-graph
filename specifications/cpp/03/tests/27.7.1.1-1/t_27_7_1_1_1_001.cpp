#include <sstream>

int main() {
    std::stringbuf buf;
    return (buf.str() == "") ? 0 : 1;
}
