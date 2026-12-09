#include <iostream>
#include <locale>
#include <sstream>

static int order[2] = {0, 0};
static int n = 0;

static void a(std::ios_base::event, std::ios_base&, int) {
    order[n++] = 1;
}

static void b(std::ios_base::event, std::ios_base&, int) {
    order[n++] = 2;
}

int main() {
    std::ostringstream os;
    os.register_callback(a, 0);
    os.register_callback(b, 0);
    os.imbue(std::locale::classic());
    return (n >= 2 && order[0] == 2 && order[1] == 1) ? 0 : 1;
}
