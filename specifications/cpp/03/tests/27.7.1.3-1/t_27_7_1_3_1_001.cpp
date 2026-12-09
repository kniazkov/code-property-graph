#include <sstream>

int main() {
    std::stringbuf buf("a");
    return (buf.sgetc() == 'a') ? 0 : 1;
}
