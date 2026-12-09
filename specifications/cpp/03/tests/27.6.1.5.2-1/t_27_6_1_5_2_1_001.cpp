#include <sstream>

int main() {
    std::stringbuf buf;
    {
        std::iostream io(&buf);
    }
    return 0;
}
