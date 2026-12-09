#include <sstream>

int main() {
    std::stringbuf buf;
    {
        std::ostream os(&buf);
    }
    return 0;
}
