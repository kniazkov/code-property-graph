#include <sstream>

int main() {
    std::stringbuf buf;
    std::ostream os(&buf);
    return (os.rdbuf() == &buf) ? 0 : 1;
}
